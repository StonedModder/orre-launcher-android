package dev.stonedmodder.execprobe;

/** Loads the probe and answers with one line per experiment. */
public final class Probe {
    static {
        System.loadLibrary("execprobe");
    }

    private Probe() {}

    /**
     * @param filesDir the app's own data directory (execute on it is normally denied)
     * @param libDir   the app's native library directory, where the linker already maps code
     * @return "memfd=<n> files=<n> lib=<n>", where 0 means the mapped bytes really were called
     */
    public static native String run(String filesDir, String libDir);
}
