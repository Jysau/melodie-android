//! ID3v2.3 and streaming MP3 encoder. No network or Android UI dependencies.
use std::ffi::c_void;
use std::fs::File;
use std::io::{self, BufWriter, Write};
type Handle = *mut c_void;
#[link(name = "mp3lame")]
extern "C" {
    fn lame_init() -> Handle;
    fn lame_close(p: Handle) -> i32;
    fn lame_set_num_channels(p: Handle, c: i32) -> i32;
    fn lame_set_in_samplerate(p: Handle, r: i32) -> i32;
    fn lame_set_out_samplerate(p: Handle, r: i32) -> i32;
    fn lame_set_brate(p: Handle, r: i32) -> i32;
    fn lame_set_quality(p: Handle, q: i32) -> i32;
    fn lame_set_bWriteVbrTag(p: Handle, b: i32) -> i32;
    fn lame_set_write_id3tag_automatic(p: Handle, b: i32);
    fn lame_init_params(p: Handle) -> i32;
    fn lame_encode_buffer_interleaved(
        p: Handle,
        inbuf: *mut i16,
        n: i32,
        out: *mut u8,
        len: i32,
    ) -> i32;
    fn lame_encode_buffer(
        p: Handle,
        left: *const i16,
        right: *const i16,
        n: i32,
        out: *mut u8,
        len: i32,
    ) -> i32;
    fn lame_encode_flush(p: Handle, out: *mut u8, len: i32) -> i32;
}
// Keep the JNI field order in sync with ImportService.java.
fn tag(fields: &[String], art: &[u8]) -> io::Result<Vec<u8>> {
    let field = |n: usize| fields.get(n).map(String::as_str).unwrap_or_default();
    melodie_id3::Tag {
        title: field(0),
        artist: field(1),
        album: field(2),
        track: field(3),
        year: field(4),
        album_artist: field(5),
        cover_jpeg: art,
    }
    .encode()
}
pub struct Encoder {
    p: Handle,
    channels: usize,
    rate: u64,
    samples: u64,
    out: BufWriter<File>,
    buf: Vec<u8>,
    pcm: Vec<i16>,
}
impl Drop for Encoder {
    fn drop(&mut self) {
        unsafe {
            lame_close(self.p);
        }
    }
}
impl Encoder {
    pub fn start(
        path: &str,
        tags: &[String],
        jpeg: &[u8],
        rate: i32,
        channels: i32,
    ) -> io::Result<Self> {
        if !(8000..=192000).contains(&rate) || !(1..=2).contains(&channels) {
            return Err(io::Error::other("format"));
        }
        let prefix = tag(tags, jpeg)?;
        let mut out = BufWriter::new(File::create(path)?);
        out.write_all(&prefix)?;
        unsafe {
            let p = lame_init();
            if p.is_null() {
                return Err(io::Error::other("LAME"));
            }
            let s = Encoder {
                p,
                channels: channels as usize,
                rate: rate as u64,
                samples: 0,
                out,
                buf: vec![0; 65536],
                pcm: Vec::with_capacity(16384),
            };
            lame_set_write_id3tag_automatic(p, 0);
            if lame_set_in_samplerate(p, rate) < 0
                || lame_set_num_channels(p, channels) < 0
                || lame_set_out_samplerate(p, if rate == 48000 { 48000 } else { 44100 }) < 0
                || lame_set_brate(p, if channels == 1 { 128 } else { 192 }) < 0
                || lame_set_quality(p, 3) < 0
                || lame_set_bWriteVbrTag(p, 0) < 0
                || lame_init_params(p) < 0
            {
                return Err(io::Error::other("init"));
            }
            Ok(s)
        }
    }
    pub fn push(&mut self, bytes: &[u8]) -> io::Result<()> {
        if bytes.len() % (self.channels * 2) != 0 {
            return Err(io::Error::other("PCM"));
        }
        for part in bytes.chunks(16384) {
            self.pcm.clear();
            self.pcm.extend(
                part.chunks_exact(2)
                    .map(|p| i16::from_le_bytes([p[0], p[1]])),
            );
            let frames = (self.pcm.len() / self.channels) as i32;
            let src = self.pcm.as_mut_ptr();
            let k = unsafe {
                if self.channels == 2 {
                    lame_encode_buffer_interleaved(
                        self.p,
                        src,
                        frames,
                        self.buf.as_mut_ptr(),
                        self.buf.len() as i32,
                    )
                } else {
                    lame_encode_buffer(
                        self.p,
                        src,
                        src,
                        frames,
                        self.buf.as_mut_ptr(),
                        self.buf.len() as i32,
                    )
                }
            };
            self.out.write_all(
                self.buf
                    .get(..k as usize)
                    .ok_or_else(|| io::Error::other("encode"))?,
            )?;
            self.samples += frames as u64;
        }
        Ok(())
    }
    pub fn finish(mut self) -> io::Result<i64> {
        if self.samples == 0 {
            return Err(io::Error::other("empty"));
        }
        let k = unsafe { lame_encode_flush(self.p, self.buf.as_mut_ptr(), self.buf.len() as i32) };
        self.out.write_all(
            self.buf
                .get(..k as usize)
                .ok_or_else(|| io::Error::other("flush"))?,
        )?;
        self.out.flush()?;
        Ok((self.samples * 1000 / self.rate) as i64)
    }
}
#[cfg(target_os = "android")]
mod android {
    use super::*;
    use jni::{
        objects::{JByteArray, JByteBuffer, JClass, JObjectArray, JString},
        JNIEnv,
    };
    use std::cell::RefCell;
    // Calls from one single Android worker. No pointers to encoder state cross JNI.
    thread_local! {static ACTIVE:RefCell<Option<Encoder>>=const{RefCell::new(None)};}
    #[no_mangle]
    pub extern "system" fn Java_fr_melodie_audio_Engine_start(
        mut e: JNIEnv,
        _: JClass,
        path: JString,
        tags: JObjectArray,
        art: JByteArray,
        rate: i32,
        ch: i32,
    ) -> u8 {
        let mut create = || -> Option<Encoder> {
            let file: String = e.get_string(&path).ok()?.into();
            let mut strings = Vec::<String>::new();
            for i in 0..6 {
                let v = JString::from(e.get_object_array_element(&tags, i).ok()?);
                strings.push(e.get_string(&v).ok()?.into());
            }
            let jpg = e.convert_byte_array(&art).ok()?;
            Encoder::start(&file, &strings, &jpg, rate, ch).ok()
        };
        ACTIVE.with(|a| {
            let v = create();
            let ok = v.is_some();
            a.replace(v);
            ok as u8
        })
    }
    #[no_mangle]
    pub extern "system" fn Java_fr_melodie_audio_Engine_push(
        e: JNIEnv,
        _: JClass,
        buffer: JByteBuffer,
        offset: i32,
        size: i32,
    ) -> u8 {
        let (Ok(ptr), Ok(cap)) = (
            e.get_direct_buffer_address(&buffer),
            e.get_direct_buffer_capacity(&buffer),
        ) else {
            return 0;
        };
        if ptr.is_null() || offset < 0 || size <= 0 || offset as u64 + size as u64 > cap as u64 {
            return 0;
        }
        // Read-only borrow limited to the lifetime of the codec's output buffer.
        let data = unsafe { std::slice::from_raw_parts(ptr.add(offset as usize), size as usize) };
        ACTIVE.with(|a| {
            a.borrow_mut()
                .as_mut()
                .is_some_and(|enc| enc.push(data).is_ok()) as u8
        })
    }
    #[no_mangle]
    pub extern "system" fn Java_fr_melodie_audio_Engine_end(_: JNIEnv, _: JClass, save: u8) -> i64 {
        ACTIVE.with(|a| {
            a.take()
                .filter(|_| save != 0)
                .and_then(|v| v.finish().ok())
                .unwrap_or(-1)
        })
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn tags() {
        let full = tag(
            &["Été 🎶".into(), "氷".into(), "Album".into(), "4/9".into()],
            &[255, 216, 255, 1, 2, 3],
        )
        .unwrap();
        assert_eq!(&full[..6], b"ID3\x03\0\0");
        let n = full[6..10]
            .iter()
            .fold(0usize, |x, b| x * 128 + *b as usize);
        assert_eq!(n + 10, full.len());
        for k in [b"TIT2", b"TPE1", b"TALB", b"TRCK", b"APIC"] {
            assert!(full.windows(4).any(|p| p == k));
        }
        assert!(!tag(&["Test".into()], &[])
            .unwrap()
            .windows(4)
            .any(|s| s == b"APIC"));
        assert!(tag(&[], b"bad jpeg").is_err());
    }
    #[test]
    fn stream() {
        let art = std::env::var("TEST_COVER")
            .ok()
            .and_then(|p| std::fs::read(p).ok())
            .unwrap_or_default();
        for channels in [1, 2] {
            let mut s = Encoder::start(
                &format!("target/test{channels}.mp3"),
                &[
                    "Été à Paris 🎶".into(),
                    "Mélodie".into(),
                    "Soleil".into(),
                    "2/3".into(),
                    "2026".into(),
                    "Artistes".into(),
                ],
                &art,
                44100,
                channels,
            )
            .unwrap();
            let mut raw = Vec::new();
            for n in 0..44100 * 3 {
                let y = ((n as f64 * 440. * std::f64::consts::TAU / 44100.).sin() * 14000.) as i16;
                for _ in 0..channels {
                    raw.extend(y.to_le_bytes());
                }
            }
            for part in raw.chunks(4096) {
                s.push(part).unwrap();
            }
            assert_eq!(s.finish().unwrap(), 3000);
        }
    }
}
