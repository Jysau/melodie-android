# melodie-id3

Write an ID3v2.3 tag for a new MP3 stream. This is the writer used by Mélodie on Android. It uses the Rust standard library, with no third-party dependencies, native libraries or network calls.

Add the library to a local project with `cargo add --path /path/to/melodie-android/crates/melodie-id3`. From this directory, run `cargo test --locked --offline` to check the writer and the example below.

```rust
use melodie_id3::Tag;

let tag = Tag {
    title: "75x9 feat Jaurès",
    artist: "Bérizien",
    track: "3/12",
    ..Tag::default()
};
let bytes = tag.encode()?;
assert_eq!(&bytes[..4], b"ID3\x03");
# Ok::<(), std::io::Error>(())
```

Set `cover_jpeg` to the bytes of a JPEG to embed the front cover. Write the returned bytes **once**, before the first MPEG audio frame. The writer does not read or replace an existing tag. Prepending it to an already tagged file creates duplicate metadata.

Text fields use UTF-16LE with a byte order mark. Each field keeps up to 600 Unicode scalar values after removing NULs. Empty fields are omitted. The writer reserves 4 KiB for later edits. It checks the JPEG signature and the 6 MiB size limit, without decoding the image.

Available under the [MIT license](LICENSE).
