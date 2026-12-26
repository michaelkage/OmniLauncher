use omni_core::{
    archive::{read_archive, write_archive},
    model::PresetDocument,
    search::{filter_apps, AppRef, Ordering},
    theme::{decode_theme, encode_theme},
    validate_preset,
};

const PRESET: &str = r##"{"schema_version":1,"preset_metadata":{"id":"test-preset","name":"Test"},"layout_hierarchy":{"type":"vertical_scroll_stack","components":[{"type":"clock_widget","style":"minimal_text_24h"},{"type":"grid","columns":4,"spacing":10}]}}"##;

#[test]
fn decodes_and_validates() {
    let document: PresetDocument = serde_json::from_str(PRESET).unwrap();
    assert!(validate_preset(&document).is_empty());
}

#[test]
fn rejects_unknown_component() {
    let document: PresetDocument = serde_json::from_str(&PRESET.replace("clock_widget", "bad")).unwrap();
    assert!(!validate_preset(&document).is_empty());
}

#[test]
fn search_returns_original_indices() {
    let apps = [
        AppRef { label: "Maps", package_name: "dev.maps" },
        AppRef { label: "Mail", package_name: "dev.mail" },
        AppRef { label: "Music", package_name: "dev.music" },
    ];
    assert_eq!(
        filter_apps(&apps, "m", &["dev.mail"], Ordering::Alphabetical, None),
        vec![0, 2]
    );
}

#[test]
fn archive_round_trip() {
    let mut bytes = Vec::new();
    write_archive(PRESET.as_bytes(), &mut bytes).unwrap();
    assert_eq!(read_archive(bytes.as_slice()).unwrap(), PRESET.as_bytes());
}

#[test]
fn rejects_oversized_archive() {
    let bytes = vec![0; omni_core::archive::MAX_ARCHIVE_BYTES + 1];
    assert!(read_archive(bytes.as_slice()).is_err());
}

#[test]
fn theme_round_trip() {
    let bytes = br##"{"schema_version":1,"pack_metadata":{"id":"midnight","name":"Midnight"},"palettes":{"light":{"primary":"#112233","secondary":"#223344","tertiary":"#334455","background":"#445566","surface":"#556677"},"dark":{"primary":"#112233","secondary":"#223344","tertiary":"#334455","background":"#445566","surface":"#556677"}}}"##;
    let theme = decode_theme(bytes).unwrap();
    assert_eq!(decode_theme(&encode_theme(&theme).unwrap()).unwrap(), theme);
}
