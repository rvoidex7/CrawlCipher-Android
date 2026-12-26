#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <unwind.h>

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

#include <mutex>
#include <thread>
#include <vector>

extern "C" int crawlcipher_run();
extern "C" void crawlcipher_reset_stop();
extern "C" void crawlcipher_request_stop();

namespace {
constexpr const char* LOG_TAG = "crawlcipher_pty";

struct PtySession {
    int masterFd;
    std::thread runtimeThread;
    std::mutex joinMutex;
    int exitCode = -1;
};

void logError(const char* message) {
    __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "%s: %s", message, strerror(errno));
}

_Unwind_Reason_Code traceFrame(struct _Unwind_Context* context, void* counter) {
    int* depth = static_cast<int*>(counter);
    if (*depth < 24) {
        void* pc = reinterpret_cast<void*>(_Unwind_GetIP(context));
        Dl_info info {};
        if (dladdr(pc, &info) != 0 && info.dli_fname != nullptr) {
            long offset = static_cast<char*>(pc) - static_cast<char*>(info.dli_fbase);
            __android_log_print(ANDROID_LOG_FATAL, LOG_TAG, "bt #%02d %s + 0x%lx (%s)",
                *depth, info.dli_fname, offset, info.dli_sname ? info.dli_sname : "?");
        } else {
            __android_log_print(ANDROID_LOG_FATAL, LOG_TAG, "bt #%02d pc %p", *depth, pc);
        }
        ++(*depth);
    }
    return _URC_NO_REASON;
}

void logCrash(int) {
    int depth = 0;
    _Unwind_Backtrace(traceFrame, &depth);
    _exit(1);
}

void installCrashLogger() {
    struct sigaction action {};
    action.sa_handler = logCrash;
    sigemptyset(&action.sa_mask);
    sigaction(SIGSEGV, &action, nullptr);
    sigaction(SIGABRT, &action, nullptr);
}

void restoreDescriptor(int savedFd, int targetFd) {
    if (savedFd >= 0) {
        dup2(savedFd, targetFd);
        close(savedFd);
    }
}

int joinRuntime(PtySession* session) {
    std::lock_guard<std::mutex> guard(session->joinMutex);
    if (session->runtimeThread.joinable()) {
        session->runtimeThread.join();
    }
    return session->exitCode;
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeStartRuntime(
    JNIEnv*,
    jobject,
    jint rows,
    jint cols
) {
    installCrashLogger();

    int masterFd = posix_openpt(O_RDWR | O_NOCTTY);
    if (masterFd < 0) {
        logError("posix_openpt failed");
        return 0;
    }

    if (grantpt(masterFd) != 0 || unlockpt(masterFd) != 0) {
        logError("grantpt/unlockpt failed");
        close(masterFd);
        return 0;
    }

    char slaveName[128] = {};
    if (ptsname_r(masterFd, slaveName, sizeof(slaveName)) != 0) {
        logError("ptsname_r failed");
        close(masterFd);
        return 0;
    }

    int slaveFd = open(slaveName, O_RDWR);
    if (slaveFd < 0) {
        logError("Opening PTY slave failed");
        close(masterFd);
        return 0;
    }

    struct winsize size {};
    size.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    size.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    if (ioctl(masterFd, TIOCSWINSZ, &size) != 0) {
        logError("Setting PTY size failed");
        close(slaveFd);
        close(masterFd);
        return 0;
    }

    auto* session = new PtySession{masterFd};
    crawlcipher_reset_stop();
    session->runtimeThread = std::thread([session, slaveFd]() {
        const int savedStdin = dup(STDIN_FILENO);
        const int savedStdout = dup(STDOUT_FILENO);
        const int savedStderr = dup(STDERR_FILENO);

        if (savedStdin < 0 || savedStdout < 0 || savedStderr < 0 ||
            dup2(slaveFd, STDIN_FILENO) < 0 ||
            dup2(slaveFd, STDOUT_FILENO) < 0 ||
            dup2(slaveFd, STDERR_FILENO) < 0) {
            logError("Redirecting terminal descriptors failed");
            session->exitCode = 1;
        } else {
            __android_log_print(ANDROID_LOG_INFO, LOG_TAG, "calling crawlcipher_run");
            session->exitCode = crawlcipher_run();
            __android_log_print(ANDROID_LOG_INFO, LOG_TAG, "crawlcipher_run returned %d", session->exitCode);
        }

        fflush(stdout);
        fflush(stderr);
        close(slaveFd);
        restoreDescriptor(savedStdin, STDIN_FILENO);
        restoreDescriptor(savedStdout, STDOUT_FILENO);
        restoreDescriptor(savedStderr, STDERR_FILENO);
    });

    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeRead(
    JNIEnv* env,
    jobject,
    jlong handle,
    jbyteArray buffer,
    jint offset,
    jint length
) {
    auto* session = reinterpret_cast<PtySession*>(handle);
    if (session == nullptr || buffer == nullptr || length <= 0) {
        return -1;
    }

    std::vector<jbyte> temp(static_cast<size_t>(length));
    const ssize_t count = read(session->masterFd, temp.data(), static_cast<size_t>(length));
    if (count <= 0) {
        return -1;
    }

    env->SetByteArrayRegion(buffer, offset, static_cast<jsize>(count), temp.data());
    return static_cast<jint>(count);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeWrite(
    JNIEnv* env,
    jobject,
    jlong handle,
    jbyteArray data,
    jint offset,
    jint length
) {
    auto* session = reinterpret_cast<PtySession*>(handle);
    if (session == nullptr || data == nullptr || length <= 0) {
        return -1;
    }

    std::vector<jbyte> temp(static_cast<size_t>(length));
    env->GetByteArrayRegion(data, offset, length, temp.data());
    const ssize_t count = write(session->masterFd, temp.data(), static_cast<size_t>(length));
    return static_cast<jint>(count);
}

extern "C" JNIEXPORT void JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeResize(
    JNIEnv*,
    jobject,
    jlong handle,
    jint rows,
    jint cols
) {
    auto* session = reinterpret_cast<PtySession*>(handle);
    if (session == nullptr) {
        return;
    }

    struct winsize size {};
    size.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    size.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    if (ioctl(session->masterFd, TIOCSWINSZ, &size) != 0) {
        logError("Resizing PTY failed");
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeWait(
    JNIEnv*,
    jobject,
    jlong handle
) {
    auto* session = reinterpret_cast<PtySession*>(handle);
    return session == nullptr ? -1 : joinRuntime(session);
}

extern "C" JNIEXPORT void JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeStop(
    JNIEnv*,
    jobject,
    jlong handle
) {
    if (handle != 0) {
        crawlcipher_request_stop();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_crawlcipher_wrapper_PtyBridge_nativeClose(
    JNIEnv*,
    jobject,
    jlong handle
) {
    auto* session = reinterpret_cast<PtySession*>(handle);
    if (session == nullptr) {
        return;
    }

    crawlcipher_request_stop();
    joinRuntime(session);
    close(session->masterFd);
    delete session;
}
