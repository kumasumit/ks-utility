//! With macOS's own tools (`hdiutil`, `ditto`, `PlistBuddy`); on the macOS runner, like the
//! Kotlin `SignedUpdateTest`. The release is signed with `update-sign.mjs` and a throwaway key,
//! so the test is skipped where there is no `node`.

use super::*;
use std::cell::RefCell;
use std::fs;

struct Folder(PathBuf);

impl Folder {
    fn new() -> Folder {
        Folder(temp_dir("ks-signed-test-").unwrap())
    }
    fn path(&self, p: &str) -> PathBuf {
        self.0.join(p)
    }
}

impl Drop for Folder {
    fn drop(&mut self) {
        let _ = Command::new("/bin/rm").arg("-rf").arg(&self.0).status();
    }
}

fn app(where_: &Path, version: &str, id: &str) -> PathBuf {
    let app = where_.join("Player.app");
    fs::create_dir_all(app.join("Contents/MacOS")).unwrap();
    fs::write(
        app.join("Contents/Info.plist"),
        format!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><plist version=\"1.0\"><dict>\
             <key>CFBundleIdentifier</key><string>{id}</string><key>CFBundleShortVersionString</key><string>{version}</string>\
             </dict></plist>"
        ),
    )
    .unwrap();
    fs::write(app.join("Contents/MacOS/Player"), version).unwrap();
    app
}

fn image(folder: &Folder, version: &str, id: &str, name: &str) -> PathBuf {
    let content = folder.path(&format!("content-{name}"));
    fs::create_dir_all(&content).unwrap();
    app(&content, version, id);
    let dmg = folder.path(name);
    output(&strings(&["/usr/bin/hdiutil", "create", "-quiet", "-srcfolder", &content.to_string_lossy(), "-volname", "Player", "-ov", &dmg.to_string_lossy()])).unwrap();
    dmg
}

/// A throwaway key and its signature of `sums`, from the release tool; `None` without node.
fn sign(folder: &Folder, sums: &[u8]) -> Option<(String, String)> {
    let tool = concat!(env!("CARGO_MANIFEST_DIR"), "/../typescript/tools/update-sign.mjs");
    let pem = folder.path("key.pem");
    let public = output(&strings(&["node", tool, "keygen", &pem.to_string_lossy()])).ok()?.trim().to_owned();
    let list = folder.path("SHA256SUMS");
    let sig = folder.path("SHA256SUMS.sig");
    fs::write(&list, sums).unwrap();
    let status = Command::new("node").args([tool, "sign", &list.to_string_lossy(), &sig.to_string_lossy(), "--public-keys", &public]).env("KS_UPDATE_KEY", fs::read_to_string(&pem).unwrap()).status().ok()?;
    status.success().then(|| (public, fs::read_to_string(&sig).unwrap()))
}

fn gone_pid() -> u32 {
    let mut c = Command::new("true").spawn().unwrap();
    let pid = c.id();
    c.wait().unwrap();
    pid
}

fn listing(dir: &Path) -> Vec<String> {
    let mut names: Vec<String> = fs::read_dir(dir).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().into_owned()).collect();
    names.sort();
    names
}

fn setup(folder: &Folder, installed_version: &str, new_version: &str, new_id: &str) -> Option<(PathBuf, PathBuf, Trust, Vec<u8>, String)> {
    let installed = app(&{
        let d = folder.path("Applications");
        fs::create_dir_all(&d).unwrap();
        d
    }, installed_version, ID);
    let name = format!("player-v{new_version}-macos-arm64.dmg");
    let dmg = image(folder, new_version, new_id, &name);
    let sums = format!("{}  {name}\n", sha256_file(&dmg).unwrap()).into_bytes();
    let (public, signature) = sign(folder, &sums)?;
    Some((installed, dmg, Trust { public_keys: vec![public], bundle_id: ID.into(), current_version: installed_version.into() }, sums, signature))
}

#[test]
fn the_new_app_is_put_beside_the_running_one_and_swapped_in_after_it_quits() {
    let folder = Folder::new();
    let Some((installed, dmg, trust, sums, signature)) = setup(&folder, "1.0.0", "1.1.0", ID) else { return println!("Skipped: no node") };
    let gone = gone_pid();
    let started = RefCell::new(Vec::<Vec<String>>::new());
    let start = |c: &[String]| -> io::Result<()> {
        started.borrow_mut().push(c.to_vec());
        Ok(())
    };
    let ctx = Context { os: "macos", exe: Some(installed.join("Contents/MacOS/Player")), pid: gone, start: &start };
    let result = install_with(&dmg, "Player", &sums, Some(&signature), &trust, &ctx).unwrap();
    assert_eq!(result, Installation::Installing);
    let mut command = started.borrow().last().unwrap().clone();
    assert_eq!((command[0].as_str(), command[2].as_str(), command[3].as_str()), ("/bin/sh", gone.to_string().as_str(), installed.to_str().unwrap()));
    let new = PathBuf::from(&command[4]);
    assert_eq!(new.parent(), installed.parent());
    assert_eq!(bundle_info(&new), Some(BundleInfo { id: ID.into(), version: "1.1.0".into() }));
    // Untouched until the script runs, and no quarantine mark on the new one.
    assert_eq!(bundle_info(&installed).unwrap().version, "1.0.0");
    assert!(!output(&strings(&["/usr/bin/xattr", &new.to_string_lossy()])).unwrap().contains("com.apple.quarantine"));
    // The script, with the opener replaced so no window opens in a test.
    command[6] = "/usr/bin/true".into();
    output(&command).unwrap();
    assert_eq!(bundle_info(&installed).unwrap().version, "1.1.0");
    assert_eq!(listing(installed.parent().unwrap()), ["Player.app"]);
    assert!(!Path::new(&command[1]).exists());
}

#[test]
fn the_old_app_comes_back_when_the_new_one_cannot_be_opened() {
    let folder = Folder::new();
    let installed = app(&folder.path("Applications"), "1.0.0", ID);
    let (new, old) = staging_paths(&installed);
    let staged = folder.path("staged");
    fs::create_dir_all(&staged).unwrap();
    fs::rename(app(&staged, "1.1.0", ID), &new).unwrap();
    // Opening fails for the new version only.
    let opener = folder.path("opener.sh");
    fs::write(&opener, "#!/bin/sh\ngrep -q 1.0.0 \"$2/Contents/Info.plist\"\n").unwrap();
    let script = folder.path("swap.sh");
    fs::write(&script, SWAP_SCRIPT).unwrap();
    let mut command = swap_command(&script, gone_pid(), &installed, &new, &old);
    command[6] = format!("/bin/sh {}", opener.display());
    // The opener is called as a command, so make it one.
    command[6] = opener.to_string_lossy().into_owned();
    Command::new("/bin/chmod").arg("+x").arg(&opener).status().unwrap();
    output(&command).unwrap();
    assert_eq!(bundle_info(&installed).unwrap().version, "1.0.0");
    assert_eq!(listing(installed.parent().unwrap()), ["Player.app"]);
}

#[test]
fn another_app_or_an_older_version_is_refused_and_nothing_changes() {
    let refused = |installed_version: &str, new_version: &str, new_id: &str, trust_id: &str| {
        let folder = Folder::new();
        let (installed, dmg, mut trust, sums, signature) = setup(&folder, installed_version, new_version, new_id)?;
        trust.bundle_id = trust_id.into();
        let start = |_: &[String]| -> io::Result<()> { panic!("nothing may start") };
        let ctx = Context { os: "macos", exe: Some(installed.join("Contents/MacOS/Player")), pid: 1, start: &start };
        let r = install_with(&dmg, "Player", &sums, Some(&signature), &trust, &ctx);
        assert_eq!(listing(installed.parent().unwrap()), ["Player.app"]);
        match r {
            Err(InstallError::Refused(r)) => Some(r),
            other => panic!("{other:?}"),
        }
    };
    let skipped = || println!("Skipped: no node");
    match refused("1.1.0", "1.0.0", ID, ID) {
        Some(r) => assert_eq!(r, Refusal::NotNewer),
        None => return skipped(),
    }
    assert_eq!(refused("1.1.0", "1.1.0", ID, ID), Some(Refusal::NotNewer));
    assert_eq!(refused("1.1.0", "1.2.0", "com.example.other", ID), Some(Refusal::WrongApp));
    assert_eq!(refused("1.1.0", "1.2.0", ID, "com.example.other"), Some(Refusal::WrongApp));
}

// issue: KU-038
#[test]
fn a_quarantined_image_and_app_end_up_installed_with_no_quarantine() {
    let folder = Folder::new();
    let Some((installed, dmg, trust, sums, signature)) = setup(&folder, "1.0.0", "1.1.0", ID) else { return println!("Skipped: no node") };
    // Marked after the checksum was taken would break it, so build a marked app inside a new image.
    let name = "player-v1.2.0-macos-arm64.dmg";
    let content = folder.path("content-q");
    fs::create_dir_all(&content).unwrap();
    let inside = app(&content, "1.2.0", ID);
    let mark = "0081;00000000;Player;";
    output(&strings(&["/usr/bin/xattr", "-wr", "com.apple.quarantine", mark, &inside.to_string_lossy()])).unwrap();
    let marked = folder.path(name);
    output(&strings(&["/usr/bin/hdiutil", "create", "-quiet", "-srcfolder", &content.to_string_lossy(), "-volname", "Player", "-ov", &marked.to_string_lossy()])).unwrap();
    output(&strings(&["/usr/bin/xattr", "-w", "com.apple.quarantine", mark, &marked.to_string_lossy()])).unwrap();
    let list = format!("{}  {name}\n", sha256_file(&marked).unwrap()).into_bytes();
    let keys = Folder::new();
    let (public, sig) = sign(&keys, &list).unwrap();
    let trust = Trust { public_keys: vec![public], ..trust };
    let _ = (dmg, sums, signature);
    let gone = gone_pid();
    let started = RefCell::new(Vec::<Vec<String>>::new());
    let start = |c: &[String]| -> io::Result<()> {
        started.borrow_mut().push(c.to_vec());
        Ok(())
    };
    let ctx = Context { os: "macos", exe: Some(installed.join("Contents/MacOS/Player")), pid: gone, start: &start };
    assert_eq!(install_with(&marked, "Player", &list, Some(&sig), &trust, &ctx).unwrap(), Installation::Installing);
    let mut command = started.borrow().last().unwrap().clone();
    assert!(!quarantine_remains(Path::new(&command[4])), "the staged app has no mark, inside or out");
    command[6] = "/usr/bin/true".into();
    output(&command).unwrap();
    assert!(!quarantine_remains(&installed), "nor has the installed app");
}

// issue: KU-038
#[test]
fn a_mark_left_or_not_checkable_is_never_treated_as_gone() {
    let folder = Folder::new();
    let marked = app(&folder.path("marked"), "1.0.0", ID);
    let clean = app(&folder.path("clean"), "1.0.0", ID);
    output(&strings(&["/usr/bin/xattr", "-w", "com.apple.quarantine", "0081;00000000;Player;", &marked.join("Contents/Info.plist").to_string_lossy()])).unwrap();
    assert!(quarantine_remains(&marked), "a mark deep inside counts");
    assert!(!quarantine_remains(&clean));
    assert!(quarantine_remains(&folder.path("missing.app")), "when it cannot be checked, the app is not installed in place");
}
