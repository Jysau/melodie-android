#![doc = include_str!("../README.md")]
#![forbid(unsafe_code)]
#![deny(missing_docs)]

use std::io;

/// Borrowed metadata for one file. Empty fields are omitted.
#[derive(Debug, Default, Clone, Copy)]
pub struct Tag<'a> {
    /// Song title (TIT2).
    pub title: &'a str,
    /// Main performer (TPE1).
    pub artist: &'a str,
    /// Album or collection (TALB).
    pub album: &'a str,
    /// Track index, optionally followed by the total, e.g. 3/12 (TRCK).
    pub track: &'a str,
    /// Recording year (TYER).
    pub year: &'a str,
    /// Album artist (TPE2).
    pub album_artist: &'a str,
    /// JPEG bytes for the front cover (APIC type 3).
    pub cover_jpeg: &'a [u8],
}

fn frame(dst: &mut Vec<u8>, name: &[u8; 4], body: &[u8]) {
    dst.extend_from_slice(name);
    dst.extend_from_slice(&(body.len() as u32).to_be_bytes());
    dst.extend_from_slice(&[0, 0]);
    dst.extend_from_slice(body);
}
impl Tag<'_> {
    /// Build a complete ID3v2.3 prefix, including its ten-byte header.
    ///
    /// A nonempty image must start with the JPEG signature and fit in 6 MiB.
    /// Returns an InvalidInput error if either check fails.
    pub fn encode(&self) -> io::Result<Vec<u8>> {
        let tags = [
            self.title,
            self.artist,
            self.album,
            self.track,
            self.year,
            self.album_artist,
        ];
        let art = self.cover_jpeg;
        let mut body = Vec::new();
        for (key, value) in [b"TIT2", b"TPE1", b"TALB", b"TRCK", b"TYER", b"TPE2"]
            .iter()
            .zip(tags)
        {
            if value
                .trim_matches(|c: char| c == '\0' || c.is_whitespace())
                .is_empty()
            {
                continue;
            }
            let mut text = vec![1, 255, 254];
            for unit in value
                .chars()
                .filter(|c| *c != '\0')
                .take(600)
                .collect::<String>()
                .encode_utf16()
            {
                text.extend(unit.to_le_bytes());
            }
            frame(&mut body, key, &text);
        }
        if !art.is_empty() {
            if art.len() > 6 * 1024 * 1024 || !art.starts_with(&[255, 216, 255]) {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidInput,
                    "expected a JPEG cover up to 6 MiB",
                ));
            }
            let mut pic = b"\0image/jpeg\0\x03\0".to_vec();
            pic.extend_from_slice(art);
            frame(&mut body, b"APIC", &pic);
        }
        // Reserve room for editing title and artist without moving the audio.
        body.resize(body.len() + 4096, 0);
        let mut header = b"ID3\x03\x00\x00".to_vec();
        for shift in [21, 14, 7, 0] {
            header.push(((body.len() >> shift) & 127) as u8);
        }
        header.extend(body);
        Ok(header)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::BTreeMap;

    fn frames(prefix: &[u8]) -> BTreeMap<&str, &[u8]> {
        assert_eq!(&prefix[..6], b"ID3\x03\0\0");
        let length = prefix[6..10].iter().fold(0usize, |n, &b| {
            assert!(b < 128);
            n * 128 + b as usize
        });
        assert_eq!(length + 10, prefix.len());
        let mut data = &prefix[10..];
        let mut result = BTreeMap::new();
        while data[0] != 0 {
            let key = std::str::from_utf8(&data[..4]).unwrap();
            let size = u32::from_be_bytes(data[4..8].try_into().unwrap()) as usize;
            assert_eq!(&data[8..10], &[0, 0]);
            assert!(result.insert(key, &data[10..10 + size]).is_none());
            data = &data[10 + size..];
        }
        assert_eq!(data, &[0; 4096]);
        result
    }

    fn decode(text: &[u8]) -> String {
        assert_eq!(&text[..3], &[1, 255, 254]);
        assert_eq!((text.len() - 3) % 2, 0);
        let units: Vec<_> = text[3..]
            .chunks_exact(2)
            .map(|pair| u16::from_le_bytes([pair[0], pair[1]]))
            .collect();
        String::from_utf16(&units).unwrap()
    }

    #[test]
    fn credits_and_track_order() {
        let bytes = Tag {
            title: "75x9 feat Jaurès",
            artist: "Bérizien",
            album: "Sélection",
            album_artist: "Collectif",
            track: "3/12",
            year: "2026",
            ..Tag::default()
        }
        .encode()
        .unwrap();
        let data = frames(&bytes);
        for (key, value) in [
            ("TIT2", "75x9 feat Jaurès"),
            ("TPE1", "Bérizien"),
            ("TALB", "Sélection"),
            ("TRCK", "3/12"),
            ("TYER", "2026"),
            ("TPE2", "Collectif"),
        ] {
            assert_eq!(decode(data[key]), value);
        }
        assert!(!data.contains_key("APIC"));
    }

    #[test]
    fn omits_empty_fields_and_truncates_whole_characters() {
        let long = "🎵".repeat(601);
        let bytes = Tag {
            title: &long,
            artist: " \0 ",
            album: "A\0B",
            ..Tag::default()
        }
        .encode()
        .unwrap();
        let data = frames(&bytes);
        assert_eq!(data.len(), 2);
        assert_eq!(decode(data["TIT2"]), "🎵".repeat(600));
        assert_eq!(decode(data["TALB"]), "AB");
    }

    #[test]
    fn embeds_cover_and_uses_big_endian_frame_size() {
        let mut jpeg = vec![0xff, 0xd8, 0xff];
        jpeg.resize(33000, 127);
        let bytes = Tag {
            cover_jpeg: &jpeg,
            ..Tag::default()
        }
        .encode()
        .unwrap();
        let image = frames(&bytes)["APIC"];
        assert_eq!(
            image.strip_prefix(b"\0image/jpeg\0\x03\0"),
            Some(jpeg.as_slice())
        );
    }

    #[test]
    fn rejects_non_jpeg_or_oversized_cover() {
        let mut big = vec![255; 6 * 1024 * 1024 + 1];
        big[1] = 216;
        for data in [b"not jpeg".as_slice(), big.as_slice()] {
            let tag = Tag {
                cover_jpeg: data,
                ..Tag::default()
            };
            assert_eq!(
                tag.encode().unwrap_err().kind(),
                io::ErrorKind::InvalidInput
            );
        }
    }
}
