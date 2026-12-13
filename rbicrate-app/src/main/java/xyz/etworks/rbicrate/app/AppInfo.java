package xyz.etworks.rbicrate.app;

/** Names, version and links used across the app. */
public final class AppInfo {

    public static final String NAME = "RBI Crate";
    public static final String AUTHOR = "Maddie/Matta (E_DX)";
    public static final String VENDOR = "RB Industries (E_DX)";
    public static final String WEBSITE = "https://edx-x11.github.io/rbicrate/";
    public static final String REPO = "https://github.com/Edx-X11/rbicrate";
    public static final String QUILL_WEBSITE = "https://quill.etworks.xyz/";

    private AppInfo() {
    }

    /** The version from the jar manifest; "dev" when run from classes. */
    public static String version() {
        String v = AppInfo.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }
}
