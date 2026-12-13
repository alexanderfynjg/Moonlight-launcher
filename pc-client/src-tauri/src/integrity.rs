//! Release-build integrity and anti-tamper guards for Minevex Client (Windows PC).
//! Uses XOR-encoded brand/domain invariants, PE header self-check, and Windows debugger checks
//! (active only in release builds so development workflows remain completely unaffected).

const XOR_KEY: u8 = 0x5D;

const EXPECTED_ID_XOR: &[u8] = &[
    b's' ^ 0x5D, b'i' ^ 0x5D, b't' ^ 0x5D, b'e' ^ 0x5D, b'.' ^ 0x5D,
    b'm' ^ 0x5D, b'i' ^ 0x5D, b'n' ^ 0x5D, b'e' ^ 0x5D, b'v' ^ 0x5D, b'e' ^ 0x5D, b'x' ^ 0x5D, b'.' ^ 0x5D,
    b'c' ^ 0x5D, b'l' ^ 0x5D, b'i' ^ 0x5D, b'e' ^ 0x5D, b'n' ^ 0x5D, b't' ^ 0x5D,
];

const EXPECTED_NAME_XOR: &[u8] = &[
    b'M' ^ 0x5D, b'i' ^ 0x5D, b'n' ^ 0x5D, b'e' ^ 0x5D, b'v' ^ 0x5D, b'e' ^ 0x5D, b'x' ^ 0x5D, b' ' ^ 0x5D,
    b'C' ^ 0x5D, b'l' ^ 0x5D, b'i' ^ 0x5D, b'e' ^ 0x5D, b'n' ^ 0x5D, b't' ^ 0x5D,
];

fn decode_xor(bytes: &[u8]) -> String {
    let raw: Vec<u8> = bytes.iter().map(|b| b ^ XOR_KEY).collect();
    String::from_utf8(raw).unwrap_or_default()
}

#[cfg(all(windows, not(debug_assertions)))]
fn debugger_attached() -> bool {
    extern "system" {
        fn IsDebuggerPresent() -> i32;
        fn GetCurrentProcess() -> isize;
        fn CheckRemoteDebuggerPresent(h_process: isize, pb_debugger_present: *mut i32) -> i32;
    }
    unsafe {
        if IsDebuggerPresent() != 0 {
            return true;
        }
        let mut remote: i32 = 0;
        if CheckRemoteDebuggerPresent(GetCurrentProcess(), &mut remote as *mut i32) != 0 && remote != 0 {
            return true;
        }
    }
    false
}

#[cfg(not(all(windows, not(debug_assertions))))]
fn debugger_attached() -> bool {
    false
}

/// Runs fast offline-safe integrity checks (< 2ms):
/// 1. Verifies Tauri identifier & productName match XOR-protected official Minevex identity (defeats hex-edit rebranding).
/// 2. Verifies the current executable starts with a valid PE ("MZ") header.
/// 3. In release builds, blocks attached native debuggers (x64dbg / WinDbg / Cheat Engine).
pub fn verify_pc_integrity(app: &tauri::AppHandle) -> Result<(), String> {
    let cfg = app.config();
    let expected_id = decode_xor(EXPECTED_ID_XOR);
    let expected_name = decode_xor(EXPECTED_NAME_XOR);

    if cfg.identifier != expected_id {
        return Err("Tampered application identifier detected.".into());
    }
    if cfg.product_name.as_deref() != Some(expected_name.as_str()) {
        return Err("Tampered application branding detected.".into());
    }

    if let Ok(exe_path) = std::env::current_exe() {
        if let Ok(mut f) = std::fs::File::open(&exe_path) {
            use std::io::Read;
            let mut hdr = [0u8; 2];
            if f.read_exact(&mut hdr).is_err() || &hdr != b"MZ" {
                return Err("Corrupted or invalid executable image.".into());
            }
        }
    }

    if debugger_attached() {
        return Err("Active debugger detected. Close debugging tools to run Minevex Client.".into());
    }
    Ok(())
}
