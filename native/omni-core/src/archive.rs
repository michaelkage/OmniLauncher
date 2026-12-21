use std::io::{Cursor, Read, Write};
use thiserror::Error;
use zip::{write::FileOptions, CompressionMethod, ZipArchive, ZipWriter};

pub const MAX_ARCHIVE_BYTES: usize = 10 * 1024 * 1024;
pub const MAX_LAYOUT_BYTES: usize = 1024 * 1024;

#[derive(Debug, Error)]
pub enum ArchiveError {
    #[error("archive exceeds 10 MiB")]
    ArchiveTooLarge,
    #[error("layout exceeds 1 MiB")]
    LayoutTooLarge,
    #[error("invalid ZIP: {0}")]
    Zip(#[from] zip::result::ZipError),
    #[error("I/O: {0}")]
    Io(#[from] std::io::Error),
    #[error("archive must contain exactly one layout.json")]
    InvalidEntries,
    #[error("layout is not UTF-8")]
    InvalidUtf8,
}

pub fn read_archive<R: Read>(input: R) -> Result<Vec<u8>, ArchiveError> {
    let mut bytes = Vec::new();
    input
        .take((MAX_ARCHIVE_BYTES + 1) as u64)
        .read_to_end(&mut bytes)?;
    if bytes.len() > MAX_ARCHIVE_BYTES {
        return Err(ArchiveError::ArchiveTooLarge);
    }

    let mut zip = ZipArchive::new(Cursor::new(bytes))?;
    if zip.len() != 1 {
        return Err(ArchiveError::InvalidEntries);
    }
    let entry = zip.by_index(0)?;
    if entry.name() != "layout.json" || entry.is_dir() {
        return Err(ArchiveError::InvalidEntries);
    }
    if entry.size() > MAX_LAYOUT_BYTES as u64 {
        return Err(ArchiveError::LayoutTooLarge);
    }

    let mut out = Vec::with_capacity(entry.size() as usize);
    entry
        .take((MAX_LAYOUT_BYTES + 1) as u64)
        .read_to_end(&mut out)?;
    if out.len() > MAX_LAYOUT_BYTES {
        return Err(ArchiveError::LayoutTooLarge);
    }
    std::str::from_utf8(&out).map_err(|_| ArchiveError::InvalidUtf8)?;
    Ok(out)
}

/// Builds the small, bounded ZIP in memory, then writes it to any Write target.
/// This supports Android SAF streams, which generally do not implement Seek.
pub fn write_archive<W: Write>(layout: &[u8], mut output: W) -> Result<(), ArchiveError> {
    if layout.len() > MAX_LAYOUT_BYTES {
        return Err(ArchiveError::LayoutTooLarge);
    }
    std::str::from_utf8(layout).map_err(|_| ArchiveError::InvalidUtf8)?;

    let cursor = Cursor::new(Vec::with_capacity(layout.len().min(MAX_ARCHIVE_BYTES)));
    let mut zip = ZipWriter::new(cursor);
    zip.start_file(
        "layout.json",
        FileOptions::default().compression_method(CompressionMethod::Deflated),
    )?;
    zip.write_all(layout)?;
    let cursor = zip.finish()?;
    let archive = cursor.into_inner();
    if archive.len() > MAX_ARCHIVE_BYTES {
        return Err(ArchiveError::ArchiveTooLarge);
    }
    output.write_all(&archive)?;
    output.flush()?;
    Ok(())
}
