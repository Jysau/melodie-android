// Feed signed 16-bit stereo PCM, 44100 Hz, on standard input.
use melodie::Encoder;
use std::io::{self, Read};
fn main() -> io::Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    if args.len() != 4 {
        return Err(io::Error::other("output.mp3 cover.jpg title artist"));
    }
    let mut enc = Encoder::start(&args[0], &args[2..], &std::fs::read(&args[1])?, 44100, 2)?;
    let mut buf = [0; 16384];
    let mut input = io::stdin().lock();
    loop {
        let mut size = 0;
        while size < buf.len() {
            let n = input.read(&mut buf[size..])?;
            if n == 0 {
                break;
            }
            size += n;
        }
        if size == 0 {
            break;
        }
        enc.push(&buf[..size])?;
    }
    enc.finish()?;
    Ok(())
}
