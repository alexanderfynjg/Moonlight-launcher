use std::fs;
use std::path::{Path, PathBuf};

use serde::Serialize;

use crate::db::AppDb;
use crate::models::ProfileRecord;

/// One warning shown before launch. Nothing here is applied automatically: the player
/// chooses "fix and continue", "continue anyway", or "don't ask me again".
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LaunchIssue {
    pub id: String,
    pub severity: String,
    pub title: String,
    pub message: String,
    pub suggestions: Vec<String>,
    /// Label of the one-click fix button, e.g. "Continue without Vulkan".
    pub fix_label: Option<String>,
    /// Enabled jar file names that the fix will rename to `.disabled`.
    pub disable_files: Vec<String>,
}

pub const ISSUE_IDS: &[&str] = &[
    "vulkan-meteor",
    "vulkan-shader-mods",
    "vulkan-sodium",
    "optifine-sodium",
    "newer-minecraft-mods",
    "fabric-api-missing",
];

fn ignore_key(id: &str) -> String {
    format!("preflight_ignore_{}", id)
}

fn mods_dir(profile: &ProfileRecord) -> PathBuf {
    Path::new(&profile.game_dir).join("mods")
}

fn enabled_jars(dir: &Path) -> Vec<String> {
    let mut out = Vec::new();
    if let Ok(rd) = fs::read_dir(dir) {
        for e in rd.flatten() {
            if let Some(n) = e.file_name().to_str() {
                if n.to_ascii_lowercase().ends_with(".jar") {
                    out.push(n.to_string());
                }
            }
        }
    }
    out.sort();
    out
}

fn matching(jars: &[String], needles: &[&str]) -> Vec<String> {
    jars.iter()
        .filter(|j| {
            let l = j.to_ascii_lowercase();
            needles.iter().any(|n| l.contains(n))
        })
        .cloned()
        .collect()
}

fn is_sodium_core(name: &str) -> bool {
    let l = name.to_ascii_lowercase();
    l.contains("sodium") && !l.contains("vulkan")
}

/// Detect known crash causes from the mod file names. Pure inspection, never writes.
pub fn scan_profile(profile: &ProfileRecord) -> Vec<LaunchIssue> {
    let mut issues = Vec::new();
    if profile.mod_loader != "fabric" {
        return issues;
    }
    let jars = enabled_jars(&mods_dir(profile));
    if jars.is_empty() {
        return issues;
    }

    let vulkan = matching(&jars, &["vulkanmod", "not-enough-vulkan", "notenoughvulkan"]);
    let has_vulkanmod = jars.iter().any(|j| j.to_ascii_lowercase().contains("vulkanmod"));
    let meteor = matching(&jars, &["meteor-client"]);

    if has_vulkanmod && !meteor.is_empty() {
        issues.push(LaunchIssue {
            id: "vulkan-meteor".into(),
            severity: "critical".into(),
            title: "VulkanMod will not work with Meteor Client".into(),
            message: "VulkanMod replaces Minecraft's renderer and cannot compile Meteor Client's shaders. The game usually opens a blank red window or crashes while loading resources.".into(),
            suggestions: vec![
                "Continue without VulkanMod (it is only renamed to .disabled, not deleted).".into(),
                "Or remove Meteor Client from the Mods tab if you want to keep VulkanMod.".into(),
                "For more FPS without Vulkan, use Sodium + Lithium + FerriteCore.".into(),
            ],
            fix_label: Some("Continue without Vulkan".into()),
            disable_files: vulkan.clone(),
        });
    }

    let shader_mods = matching(&jars, &["iris", "oculus"]);
    if has_vulkanmod && !shader_mods.is_empty() {
        issues.push(LaunchIssue {
            id: "vulkan-shader-mods".into(),
            severity: "warning".into(),
            title: "Shader mods do not work with VulkanMod".into(),
            message: "Iris/Oculus shader packs need the OpenGL renderer. With VulkanMod installed they will not load and can crash the game on start.".into(),
            suggestions: vec![
                "Continue without VulkanMod to use shaders.".into(),
                "Or disable Iris/Oculus in the Mods tab if you prefer VulkanMod.".into(),
            ],
            fix_label: Some("Continue without Vulkan".into()),
            disable_files: vulkan.clone(),
        });
    }

    let sodium = jars.iter().any(|j| is_sodium_core(j));
    if has_vulkanmod && sodium {
        issues.push(LaunchIssue {
            id: "vulkan-sodium".into(),
            severity: "critical".into(),
            title: "VulkanMod and Sodium cannot run together".into(),
            message: "Both mods replace the renderer. Having both installed causes mixin conflicts and startup crashes.".into(),
            suggestions: vec![
                "Continue without VulkanMod and keep Sodium (recommended, most compatible).".into(),
                "Or remove Sodium and Sodium Extra from the Mods tab to use VulkanMod only.".into(),
            ],
            fix_label: Some("Continue without Vulkan".into()),
            disable_files: vulkan.clone(),
        });
    }

    let optifine = matching(&jars, &["optifine", "optifabric"]);
    if !optifine.is_empty() && sodium {
        issues.push(LaunchIssue {
            id: "optifine-sodium".into(),
            severity: "critical".into(),
            title: "OptiFine and Sodium are incompatible".into(),
            message: "OptiFine and Sodium both rewrite rendering code, so Fabric stops with a mixin error.".into(),
            suggestions: vec![
                "Continue without OptiFine/OptiFabric and use Sodium + Iris instead.".into(),
            ],
            fix_label: Some("Continue without OptiFine".into()),
            disable_files: optifine,
        });
    }

    let is_mc26 = profile.mc_version.starts_with("26.") || profile.mc_version.starts_with("1.26.");
    if !is_mc26 {
        let newer: Vec<String> = jars
            .iter()
            .filter(|j| {
                let l = j.to_ascii_lowercase();
                l.contains("+26.") || l.contains("-26.") || l.contains("_26.") || l.contains("mc26")
            })
            .cloned()
            .collect();
        if !newer.is_empty() {
            issues.push(LaunchIssue {
                id: "newer-minecraft-mods".into(),
                severity: "critical".into(),
                title: "Mods built for a newer Minecraft version".into(),
                message: format!(
                    "These files look like Minecraft 26.x builds and will crash on {}: {}.",
                    profile.mc_version,
                    newer.join(", ")
                ),
                suggestions: vec![
                    "Continue without them, or reinstall a 1.21.11 build from the Mods tab.".into(),
                ],
                fix_label: Some("Continue without these mods".into()),
                disable_files: newer,
            });
        }
    }

    let has_fabric_api = jars.iter().any(|j| j.to_ascii_lowercase().contains("fabric-api"));
    if !has_fabric_api && jars.len() > 1 {
        issues.push(LaunchIssue {
            id: "fabric-api-missing".into(),
            severity: "warning".into(),
            title: "Fabric API is missing".into(),
            message: "Most Fabric mods need Fabric API. Without it the game can stop on startup with a missing class error.".into(),
            suggestions: vec![
                "Open the Mods tab, search \"Fabric API\" and install it for 1.21.11.".into(),
                "Ignore this warning if none of your mods require it.".into(),
            ],
            fix_label: None,
            disable_files: Vec::new(),
        });
    }

    issues
}

pub fn preflight(db: &AppDb, profile: &ProfileRecord) -> Vec<LaunchIssue> {
    scan_profile(profile)
        .into_iter()
        .filter(|i| db.get_kv(&ignore_key(&i.id)).as_deref() != Some("1"))
        .collect()
}

/// Renames the jars named by the issues to `.disabled`. Only files returned by a fresh
/// scan are touched, so the frontend cannot ask for arbitrary paths.
pub fn apply_fixes(profile: &ProfileRecord, issue_ids: &[String]) -> Vec<String> {
    let dir = mods_dir(profile);
    let mut notes = Vec::new();
    for issue in scan_profile(profile) {
        if !issue_ids.contains(&issue.id) {
            continue;
        }
        for f in &issue.disable_files {
            let from = dir.join(f);
            let to = dir.join(format!("{}.disabled", f));
            if from.exists() && fs::rename(&from, &to).is_ok() {
                notes.push(format!("Disabled {} ({})", f, issue.title));
            }
        }
    }
    notes
}

pub fn ignore(db: &AppDb, issue_id: &str) -> Result<(), String> {
    if !ISSUE_IDS.contains(&issue_id) {
        return Err("Unknown warning id.".into());
    }
    db.set_kv(&ignore_key(issue_id), "1")
}

pub fn reset_ignored(db: &AppDb) {
    for id in ISSUE_IDS {
        let _ = db.set_kv(&ignore_key(id), "0");
    }
}

fn tail_lines(path: &Path, max: usize) -> String {
    match fs::read_to_string(path) {
        Ok(s) => {
            let lines: Vec<&str> = s.lines().collect();
            let start = lines.len().saturating_sub(max);
            lines[start..].join("\n")
        }
        Err(_) => "(not found)".into(),
    }
}

fn head_lines(path: &Path, max: usize) -> String {
    match fs::read_to_string(path) {
        Ok(s) => s.lines().take(max).collect::<Vec<_>>().join("\n"),
        Err(_) => "(not found)".into(),
    }
}

/// Plain-text report the player can paste to support. Contains no tokens or credentials.
pub fn build_debug_report(profile: &ProfileRecord, launcher_logs: &[String], app_version: &str) -> String {
    let game_dir = Path::new(&profile.game_dir);
    let mut out = String::new();
    out.push_str(&format!("Minevex Client {}\n", app_version));
    out.push_str(&format!("OS: {} ({})\n", std::env::consts::OS, std::env::consts::ARCH));
    out.push_str(&format!(
        "Profile: {} | MC {} | {} {} | RAM {} MB | renderer {}\n",
        profile.name,
        profile.mc_version,
        profile.mod_loader,
        profile.loader_version.clone().unwrap_or_default(),
        profile.ram_mb,
        profile.renderer.clone().unwrap_or_else(|| "default".into())
    ));
    out.push_str(&format!("Game dir: {}\n", profile.game_dir));

    out.push_str("\n== Detected problems ==\n");
    let issues = scan_profile(profile);
    if issues.is_empty() {
        out.push_str("none\n");
    }
    for i in &issues {
        out.push_str(&format!("[{}] {}: {}\n", i.severity, i.title, i.message));
    }

    // Launcher events: tagged signal/sync/settings lines extracted up front
    // (mirrors the mobile Debug Center), so future bug reports show what the
    // launcher did without digging through the raw launcher log below.
    {
        let tags = ["[SIGNAL]", "[MODSYNC]", "[UPDATE]", "[SETTINGS]", "[PROFILE]", "[ACCOUNT]", "[IMPORT]", "[DOWNLOAD]", "[SKINSYNC]"];
        let events: Vec<&String> = launcher_logs.iter().filter(|l| tags.iter().any(|t| l.contains(t))).collect();
        out.push_str("\n== Launcher Events (signals & mods sync) ==\n");
        if events.is_empty() {
            out.push_str("(No launcher events yet. Toggle/install a mod or launch the game once, then reopen.)\n");
        } else {
            let start = events.len().saturating_sub(60);
            for l in &events[start..] {
                out.push_str(l);
                out.push('\n');
            }
        }
    }

    out.push_str("\n== Mods ==\n");
    if let Ok(rd) = fs::read_dir(game_dir.join("mods")) {
        let mut names: Vec<String> = rd
            .flatten()
            .filter_map(|e| e.file_name().to_str().map(|s| s.to_string()))
            .filter(|n| n.ends_with(".jar") || n.ends_with(".disabled"))
            .collect();
        names.sort();
        for n in names {
            out.push_str(&format!("{}\n", n));
        }
    }

    out.push_str("\n== Launcher log ==\n");
    let start = launcher_logs.len().saturating_sub(250);
    out.push_str(&launcher_logs[start..].join("\n"));

    out.push_str("\n\n== logs/latest.log (last 300 lines) ==\n");
    out.push_str(&tail_lines(&game_dir.join("logs").join("latest.log"), 300));

    let crash_dir = game_dir.join("crash-reports");
    let mut newest: Option<(std::time::SystemTime, PathBuf)> = None;
    if let Ok(rd) = fs::read_dir(&crash_dir) {
        for e in rd.flatten() {
            if let Ok(m) = e.metadata() {
                if let Ok(t) = m.modified() {
                    if newest.as_ref().map(|(bt, _)| t > *bt).unwrap_or(true) {
                        newest = Some((t, e.path()));
                    }
                }
            }
        }
    }
    out.push_str("\n\n== Newest crash report (first 150 lines) ==\n");
    match newest {
        Some((_, p)) => {
            out.push_str(&format!("{}\n", p.display()));
            out.push_str(&head_lines(&p, 150));
        }
        None => out.push_str("(none)"),
    }
    out.push('\n');
    out
}
