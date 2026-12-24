use omni_core::{model::PresetDocument, validate_preset};

const VALID: &str = include_str!("../../../app/src/test/resources/preset-fixtures/valid-nested.json");
const INVALID_COMPONENT: &str =
    include_str!("../../../app/src/test/resources/preset-fixtures/invalid-component.json");

#[test]
fn shared_valid_fixture_decodes_and_validates() {
    let document: PresetDocument = serde_json::from_str(VALID).unwrap();
    assert!(validate_preset(&document).is_empty());
    assert_eq!(document.layout_hierarchy.components.len(), 3);
    assert_eq!(document.layout_hierarchy.components[1].kind, "date_widget");
    assert_eq!(
        document.layout_hierarchy.components[1].children[0].kind,
        "grid"
    );
    assert!(!document.layout_hierarchy.components[1].children[0].show_search);
}

#[test]
fn shared_invalid_component_fixture_is_rejected_semantically() {
    let document: PresetDocument = serde_json::from_str(INVALID_COMPONENT).unwrap();
    let issues = validate_preset(&document);
    assert!(issues.iter().any(|issue| {
        issue.path == "$.layout_hierarchy.components[0].type"
            && issue.message == "Unknown component type."
    }));
}

#[test]
fn signed_numeric_values_reach_validation_instead_of_failing_deserialization() {
    let negative_columns = VALID.replace("\"columns\": 4", "\"columns\": -1");
    let document: PresetDocument = serde_json::from_str(&negative_columns).unwrap();
    assert!(validate_preset(&document)
        .iter()
        .any(|issue| issue.path.ends_with(".columns")));

    let negative_padding = VALID.replace("\"top\": 12", "\"top\": -1");
    let document: PresetDocument = serde_json::from_str(&negative_padding).unwrap();
    assert!(validate_preset(&document)
        .iter()
        .any(|issue| issue.path == "$.layout_hierarchy.padding"));
}
