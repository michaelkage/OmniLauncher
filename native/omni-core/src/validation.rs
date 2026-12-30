use crate::model::PresetDocument;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ValidationIssue {
    pub path: String,
    pub message: String,
}

#[derive(Debug, Clone, Copy)]
pub struct ValidationLimits {
    pub max_root_components: usize,
    pub max_children: usize,
    pub max_total_components: usize,
    pub max_depth: usize,
}

impl Default for ValidationLimits {
    fn default() -> Self {
        Self {
            max_root_components: 100,
            max_children: 100,
            max_total_components: 500,
            max_depth: 12,
        }
    }
}

pub fn validate_preset(document: &PresetDocument) -> Vec<ValidationIssue> {
    validate_with_limits(document, ValidationLimits::default())
}

pub fn validate_with_limits(
    document: &PresetDocument,
    limits: ValidationLimits,
) -> Vec<ValidationIssue> {
    let mut issues = Vec::new();

    if document.schema_version != 1 {
        add(&mut issues, "$.schema_version", "Expected schema version 1.");
    }

    let metadata = &document.preset_metadata;
    if metadata.id.is_empty()
        || metadata.id.len() > 64
        || !metadata
            .id
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || matches!(byte, b'.' | b'_' | b'-'))
    {
        add(&mut issues, "$.preset_metadata.id", "Invalid preset ID.");
    }
    if metadata.name.trim().is_empty() {
        add(&mut issues, "$.preset_metadata.name", "Name cannot be blank.");
    }
    if document.layout_hierarchy.kind != "vertical_scroll_stack" {
        add(
            &mut issues,
            "$.layout_hierarchy.type",
            "Unsupported root layout type.",
        );
    }

    let padding = &document.layout_hierarchy.padding;
    if [padding.top, padding.left, padding.right, padding.bottom]
        .iter()
        .any(|value| !(0..=256).contains(value))
    {
        add(
            &mut issues,
            "$.layout_hierarchy.padding",
            "Padding must be between 0 and 256 dp.",
        );
    }
    if document.layout_hierarchy.components.len() > limits.max_root_components {
        add(
            &mut issues,
            "$.layout_hierarchy.components",
            "Too many root components.",
        );
    }

    fn walk(
        components: &[crate::model::LayoutComponent],
        path: &str,
        depth: usize,
        count: &mut usize,
        limits: ValidationLimits,
        issues: &mut Vec<ValidationIssue>,
    ) {
        if depth > limits.max_depth {
            add(issues, path, "Component nesting exceeds maximum depth.");
            return;
        }

        for (index, component) in components.iter().enumerate() {
            *count += 1;
            let component_path = format!("{path}[{index}]");
            if *count > limits.max_total_components {
                add(issues, &component_path, "Too many components.");
                return;
            }

            if !matches!(
                component.kind.as_str(),
                "clock_widget" | "date_widget" | "weather_widget" | "currency_widget" | "expense_widget" | "search_widget" | "app_list_container" | "list" | "grid" | "dock" | "stack"
            ) {
                add(
                    issues,
                    &format!("{component_path}.type"),
                    "Unknown component type.",
                );
            }
            if component
                .max_visible_items
                .is_some_and(|value| !(1..=500).contains(&value))
            {
                add(
                    issues,
                    &format!("{component_path}.max_visible_items"),
                    "Must be between 1 and 500.",
                );
            }
            if !(1..=8).contains(&component.columns) {
                add(
                    issues,
                    &format!("{component_path}.columns"),
                    "Must be between 1 and 8.",
                );
            }
            if !(0..=64).contains(&component.spacing) {
                add(
                    issues,
                    &format!("{component_path}.spacing"),
                    "Must be between 0 and 64 dp.",
                );
            }
            if component.children.len() > limits.max_children {
                add(
                    issues,
                    &format!("{component_path}.children"),
                    "Too many children.",
                );
            }
            walk(
                &component.children,
                &format!("{component_path}.children"),
                depth + 1,
                count,
                limits,
                issues,
            );
        }
    }

    let mut count = 0;
    walk(
        &document.layout_hierarchy.components,
        "$.layout_hierarchy.components",
        1,
        &mut count,
        limits,
        &mut issues,
    );
    issues
}

fn add(issues: &mut Vec<ValidationIssue>, path: &str, message: &str) {
    issues.push(ValidationIssue {
        path: path.into(),
        message: message.into(),
    });
}
