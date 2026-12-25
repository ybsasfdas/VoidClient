use cargo_packager_updater::Update;
#[cfg(test)]
use oneclient_java::{HostArch, HostOs, HostTarget};

pub const UPDATER_PUBKEY: &str = "dW50cnVzdGVkIGNvbW1lbnQ6IG1pbmlzaWduIHB1YmxpYyBrZXk6IDFGODk3MkMyMjg0MjFDMDUKUldRRkhFSW93bktKSHpkWjNEMXNzaDVINVpCTU8xSnhuK2RnV0dTZ2FkcFJWbG1zUkhGYTNjaUkK";
pub const UPDATER_ENDPOINT: &str =
    "https://github.com/Polyfrost/OneLauncher/releases/latest/download/latest.json";
pub const RELEASES_URL: &str = "https://github.com/Polyfrost/OneLauncher/releases/latest";

pub fn can_self_update() -> bool {
    false
}

pub fn check_for_update() -> anyhow::Result<Option<Update>> {
    // Self-updates against upstream OneClient releases are disabled so VoidClient
    // never overwrites itself with stock OneClient.
    Ok(None)
}

#[cfg(test)]
fn native_update_target(built_for: HostTarget, native: HostArch) -> Option<&'static str> {
    match (built_for.os, built_for.arch, native) {
        (HostOs::Windows, HostArch::X86_64, HostArch::Aarch64) => Some("windows-aarch64"),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_an_emulated_windows_x64_build_moves_to_arm64() {
        let target = |os, arch, native| native_update_target(HostTarget { arch, os }, native);
        let (x64, arm64) = (HostArch::X86_64, HostArch::Aarch64);

        assert_eq!(target(HostOs::Windows, x64, arm64), Some("windows-aarch64"));
        assert_eq!(target(HostOs::Windows, x64, x64), None);
        assert_eq!(target(HostOs::Windows, arm64, arm64), None);
        assert_eq!(target(HostOs::MacOs, x64, arm64), None);
    }
}
