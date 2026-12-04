use super::*;

// issue: KU-035
#[test]
fn many_threads_get_different_temporary_folders_and_names() {
    let threads = |work: fn() -> Vec<String>| -> Vec<String> {
        (0..8).map(|_| std::thread::spawn(work)).collect::<Vec<_>>().into_iter().flat_map(|t| t.join().unwrap()).collect()
    };
    let names = threads(|| (0..40).map(|_| unique()).collect());
    let distinct: std::collections::BTreeSet<&String> = names.iter().collect();
    assert_eq!(distinct.len(), names.len());
    let dirs = threads(|| (0..10).map(|_| temp_dir("ks-unique-test-").unwrap().to_string_lossy().into_owned()).collect());
    let distinct: std::collections::BTreeSet<&String> = dirs.iter().collect();
    assert_eq!(distinct.len(), dirs.len());
    for d in &dirs {
        std::fs::remove_dir(d).unwrap();
    }
}
