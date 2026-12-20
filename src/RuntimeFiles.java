package fr.melodie.audio;
import android.content.Context;
import android.os.Build;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class RuntimeFiles {
    static void wipe(File f) {
        File[] children = f.listFiles();
        if (children != null)
            for (File c : children) wipe(c);
        f.delete();
    }
    static void copy(InputStream input, OutputStream output) throws IOException {
        try (InputStream in = input; OutputStream out = new BufferedOutputStream(output)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) {
                Engine.active();
                out.write(buf, 0, n);
            }
        }
    }
    static void extract(Context c, String asset, File root) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(c.getAssets().open(asset)))) {
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zip.getNextEntry()) != null) {
                if (e.isDirectory())
                    continue;
                Engine.active();
                String k = e.getName();
                if (k.startsWith("/") || k.contains(".."))
                    throw new IOException();
                File target = new File(root, k);
                target.getParentFile().mkdirs();
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                    int n;
                    while ((n = zip.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
        }
    }
    static synchronized ProcessBuilder process(Context c, File work, String url, String choice)
        throws Exception {
        File root = new File(c.getNoBackupFilesDir(), "runtime1"), usr = new File(root, "usr");
        File libs = new File(c.getApplicationInfo().nativeLibraryDir), stamp = new File(root, ".ready");
        if (!stamp.exists()) {
            wipe(root);
            root.mkdirs();
            String arch = libs.getName();
            String abi = arch.equals("arm64") ? "arm64-v8a"
                : arch.equals("arm")          ? "armeabi-v7a"
                : arch.equals("x86_64")       ? "x86_64"
                                              : Build.SUPPORTED_ABIS[0];
            extract(c, abi + ".zip", root);
            extract(c, "modules.zip", new File(root, "packages"));
            if (!stamp.createNewFile())
                throw new IOException();
        }
        File script = new File(work, "importer.py");
        copy(c.getAssets().open("importer.py"), new FileOutputStream(script));
        ProcessBuilder p = new ProcessBuilder(new File(libs, "libpython.so").getPath(), "-B", "-u",
            script.getPath(), url, choice, new File(libs, "libqjs.so").getPath());
        p.redirectErrorStream(true);
        p.directory(work);
        Map<String, String> env = p.environment();
        env.put("LD_LIBRARY_PATH", usr + "/lib");
        env.put("PYTHONHOME", usr.getPath());
        env.put("PYTHONPATH", root + "/packages");
        env.put("PYTHONUTF8", "1");
        env.put("HOME", work.getPath());
        env.put("TMPDIR", work.getPath());
        env.put("SSL_CERT_FILE", usr + "/etc/tls/cert.pem");
        return p;
    }
}
