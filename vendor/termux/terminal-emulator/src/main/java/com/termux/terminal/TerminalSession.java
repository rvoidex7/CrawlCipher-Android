package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;

/**
 * In-process adapter for the Termux terminal emulator. Output from the app's own
 * native runtime is appended on the main thread; input is written directly to the
 * native PTY instead of spawning a child shell process.
 */
public final class TerminalSession extends TerminalOutput {

    public interface Host {
        void write(byte[] data, int offset, int count);
        void resize(int columns, int rows);
    }

    private static final int MSG_NEW_INPUT = 1;

    private final Host mHost;
    private final Integer mTranscriptRows;
    private final TerminalSessionClient mClient;
    private final ByteQueue mProcessToTerminalIOQueue = new ByteQueue(4096);
    private final byte[] mUtf8InputBuffer = new byte[5];
    private MainThreadHandler mMainThreadHandler;

    TerminalEmulator mEmulator;

    public TerminalSession(Host host, Integer transcriptRows, TerminalSessionClient client) {
        mHost = host;
        mTranscriptRows = transcriptRows;
        mClient = client;
    }

    public void updateSize(int columns, int rows) {
        if (mEmulator == null) {
            mEmulator = new TerminalEmulator(this, columns, rows, mTranscriptRows, mClient);
        } else {
            mEmulator.resize(columns, rows);
        }
        mHost.resize(columns, rows);
    }

    public synchronized void onOutput(byte[] data, int count) {
        if (count <= 0 || !mProcessToTerminalIOQueue.write(data, 0, count)) return;
        if (mMainThreadHandler == null) mMainThreadHandler = new MainThreadHandler(this);
        mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    @Override
    public void write(byte[] data, int offset, int count) {
        mHost.write(data, offset, count);
    }

    /** Write the Unicode code point to the terminal encoded in UTF-8. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }

        int bufferPosition = 0;
        if (prependEscape) mUtf8InputBuffer[bufferPosition++] = 27;

        if (codePoint <= /* 7 bits */0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= /* 11 bits */0b11111111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= /* 16 bits */0b1111111111111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    protected void notifyScreenUpdate() {
        mClient.onTextChanged(this);
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

    private static final class MainThreadHandler extends Handler {
        private final byte[] mReceiveBuffer = new byte[4 * 1024];
        private final TerminalSession mSession;

        MainThreadHandler(TerminalSession session) {
            super(Looper.getMainLooper());
            mSession = session;
        }

        @Override
        public void handleMessage(Message msg) {
            TerminalSession session = mSession;
            if (session == null || session.mEmulator == null) return;
            int bytesRead = session.mProcessToTerminalIOQueue.read(mReceiveBuffer, false);
            if (bytesRead > 0) {
                session.mEmulator.append(mReceiveBuffer, bytesRead);
                session.notifyScreenUpdate();
            }
        }
    }
}
