#[derive(Debug, Clone, Copy)]
pub struct AppRef<'a> {
    pub label: &'a str,
    pub package_name: &'a str,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Ordering {
    Original,
    Alphabetical,
}

/// Returns indices into the caller-owned app slice; app records are never cloned.
pub fn filter_apps(
    apps: &[AppRef<'_>],
    query: &str,
    excluded: &[&str],
    ordering: Ordering,
    limit: Option<usize>,
) -> Vec<usize> {
    let needle = query.trim().to_lowercase();
    let mut ids = Vec::with_capacity(apps.len().min(limit.unwrap_or(apps.len())));

    for (i, app) in apps.iter().enumerate() {
        if excluded.contains(&app.package_name) {
            continue;
        }
        if !needle.is_empty()
            && !app.label.to_lowercase().contains(&needle)
            && !app.package_name.to_lowercase().contains(&needle)
        {
            continue;
        }
        ids.push(i);
    }

    if ordering == Ordering::Alphabetical {
        ids.sort_by_cached_key(|index| apps[*index].label.to_lowercase());
    }
    if let Some(max_results) = limit {
        ids.truncate(max_results);
    }
    ids
}
