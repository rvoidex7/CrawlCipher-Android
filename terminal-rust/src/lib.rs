use alacritty_terminal::event::VoidListener;
use alacritty_terminal::grid::Dimensions;
use alacritty_terminal::term::{Config, Term};
use alacritty_terminal::vte::ansi::{Color, NamedColor, Processor, Rgb};
use jni::objects::{JByteArray, JClass};
use jni::sys::{jint, jintArray, jlong, jsize};
use jni::JNIEnv;
use std::sync::Mutex;

struct Size {
    columns: usize,
    screen_lines: usize,
}

impl Dimensions for Size {
    fn total_lines(&self) -> usize {
        self.screen_lines
    }

    fn screen_lines(&self) -> usize {
        self.screen_lines
    }

    fn columns(&self) -> usize {
        self.columns
    }
}

struct Terminal {
    processor: Processor,
    term: Term<VoidListener>,
}

const NAMED: [Rgb; 16] = [
    Rgb { r: 0, g: 0, b: 0 },
    Rgb { r: 205, g: 0, b: 0 },
    Rgb { r: 0, g: 205, b: 0 },
    Rgb { r: 205, g: 205, b: 0 },
    Rgb { r: 0, g: 0, b: 238 },
    Rgb { r: 205, g: 0, b: 205 },
    Rgb { r: 0, g: 205, b: 205 },
    Rgb { r: 229, g: 229, b: 229 },
    Rgb { r: 127, g: 127, b: 127 },
    Rgb { r: 255, g: 0, b: 0 },
    Rgb { r: 0, g: 255, b: 0 },
    Rgb { r: 255, g: 255, b: 0 },
    Rgb { r: 92, g: 92, b: 255 },
    Rgb { r: 255, g: 0, b: 255 },
    Rgb { r: 0, g: 255, b: 255 },
    Rgb { r: 255, g: 255, b: 255 },
];

const FOREGROUND: Rgb = Rgb { r: 216, g: 255, b: 216 };
const BACKGROUND: Rgb = Rgb { r: 16, g: 16, b: 16 };

fn indexed_rgb(index: u8) -> Rgb {
    let index = index as usize;
    if index < 16 {
        NAMED[index]
    } else if index < 232 {
        let cube = |v: usize| if v == 0 { 0 } else { 55 + v * 40 };
        let i = index - 16;
        Rgb {
            r: cube(i / 36) as u8,
            g: cube((i / 6) % 6) as u8,
            b: cube(i % 6) as u8,
        }
    } else {
        let gray = (8 + (index - 232) * 10) as u8;
        Rgb { r: gray, g: gray, b: gray }
    }
}

fn argb(color: Color) -> jint {
    let rgb = match color {
        Color::Spec(rgb) => rgb,
        Color::Indexed(index) => indexed_rgb(index),
        Color::Named(named) => match named {
            NamedColor::Foreground
            | NamedColor::BrightForeground
            | NamedColor::DimForeground => FOREGROUND,
            NamedColor::Background => BACKGROUND,
            NamedColor::Cursor => Rgb { r: 255, g: 255, b: 255 },
            other if (NamedColor::DimBlack as usize..=NamedColor::DimWhite as usize)
                .contains(&(other as usize)) =>
            {
                let index = (other as usize - NamedColor::DimBlack as usize) % 16;
                let rgb = NAMED[index];
                Rgb {
                    r: rgb.r / 2,
                    g: rgb.g / 2,
                    b: rgb.b / 2,
                }
            }
            other => NAMED[(other as usize) % 16],
        },
    };
    (0xff << 24) | ((rgb.r as jint) << 16) | ((rgb.g as jint) << 8) | (rgb.b as jint)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_crawlcipher_wrapper_TerminalNative_nativeCreate(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    columns: jint,
    rows: jint,
) -> jlong {
    let size = Size {
        columns: columns.max(1) as usize,
        screen_lines: rows.max(1) as usize,
    };
    let terminal = Terminal {
        processor: Processor::new(),
        term: Term::new(Config::default(), &size, VoidListener),
    };
    Box::into_raw(Box::new(Mutex::new(terminal))) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_crawlcipher_wrapper_TerminalNative_nativeAdvance(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jlong,
    bytes: JByteArray<'_>,
    offset: jint,
    length: jint,
) {
    if handle == 0 || length <= 0 || offset < 0 {
        return;
    }
    let Ok(buffer) = env.convert_byte_array(bytes) else {
        return;
    };
    let start = offset as usize;
    let end = start.saturating_add(length as usize).min(buffer.len());
    if start >= end {
        return;
    }
    let terminal = unsafe { &*(handle as *const Mutex<Terminal>) };
    let mut state = terminal.lock().unwrap();
    let Terminal { processor, term } = &mut *state;
    processor.advance(term, &buffer[start..end]);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_crawlcipher_wrapper_TerminalNative_nativeResize(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jlong,
    columns: jint,
    rows: jint,
) {
    if handle == 0 || columns <= 0 || rows <= 0 {
        return;
    }
    let terminal = unsafe { &*(handle as *const Mutex<Terminal>) };
    let mut state = terminal.lock().unwrap();
    state.term.resize(Size {
        columns: columns as usize,
        screen_lines: rows as usize,
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_crawlcipher_wrapper_TerminalNative_nativeCells(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jlong,
) -> jintArray {
    if handle == 0 {
        return std::ptr::null_mut();
    }
    let terminal = unsafe { &*(handle as *const Mutex<Terminal>) };
    let state = terminal.lock().unwrap();
    let grid = state.term.grid();
    let mut cells = Vec::with_capacity(grid.screen_lines() * grid.columns() * 3);
    for indexed in state.term.renderable_content().display_iter {
        cells.push(indexed.cell.c as jint);
        cells.push(argb(indexed.cell.fg));
        cells.push(argb(indexed.cell.bg));
    }
    let Ok(array) = env.new_int_array(cells.len() as jsize) else {
        return std::ptr::null_mut();
    };
    if env.set_int_array_region(&array, 0, &cells).is_err() {
        return std::ptr::null_mut();
    }
    array.into_raw() as jintArray
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_crawlcipher_wrapper_TerminalNative_nativeDestroy(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jlong,
) {
    if handle != 0 {
        drop(unsafe { Box::from_raw(handle as *mut Mutex<Terminal>) });
    }
}
