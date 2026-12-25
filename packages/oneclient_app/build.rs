fn main() {
    #[cfg(windows)]
    {
        let mut res = winresource::WindowsResource::new();
        res.set_icon("icons/icon.ico");

        let version = env!("CARGO_PKG_VERSION");
        res.set("CompanyName", "VoidClient");
        res.set("ProductName", "VoidClient");
        res.set("FileDescription", "VoidClient Minecraft Launcher");
        res.set("LegalCopyright", "© 2026 VoidClient (GPL-3.0, based on OneClient)");
        res.set("OriginalFilename", "VoidClient.exe");
        res.set("InternalName", "voidclient_app");
        res.set("FileVersion", version);
        res.set("ProductVersion", version);

        res.compile()
            .expect("failed to embed Windows icon resource");
    }
}
