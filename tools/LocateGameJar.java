import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Pattern;

class LocateGameJar {
    private static final String JAR = "projectzomboid.jar";
    private static final Pattern STEAM_PATH = Pattern.compile("(?m)^\\s*SteamPath\\s+REG_SZ\\s+(.+)$");
    private static final Pattern LIBRARY_PATH = Pattern.compile("\"path\"\\s*\"([^\"]+)\"");
    private static final Pattern INSTALL_DIR = Pattern.compile("\"installdir\"\\s*\"([^\"]+)\"");

    public static void main(String[] args) throws IOException, InterruptedException {
        Path destination = Path.of(args[0]);
        Path source = locate(args[1]);
        if (!Files.isRegularFile(destination) || Files.mismatch(source, destination) != -1) {
            Files.createDirectories(destination.getParent());
            Path temporary = Files.createTempFile(destination.getParent(), "game-", ".tmp");
            try {
                Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
        System.out.println("Project Zomboid game JAR: " + source);
    }

    private static Path locate(String override) throws IOException, InterruptedException {
        String configured = override.isBlank() ? System.getenv("PZ_GAME_JAR") : override;
        if (configured != null && !configured.isBlank()) {
            Path jar = Path.of(configured).toAbsolutePath().normalize();
            if (Files.isRegularFile(jar)) return jar;
            throw new IOException("Configured Project Zomboid game JAR does not exist: " + jar);
        }

        var roots = steamRoots();
        var libraries = new LinkedHashSet<>(roots);
        for (Path root : roots) {
            Path folders = root.resolve("steamapps/libraryfolders.vdf");
            if (!Files.isRegularFile(folders)) continue;
            var paths = LIBRARY_PATH.matcher(Files.readString(folders));
            while (paths.find()) libraries.add(Path.of(unescape(paths.group(1))));
        }
        for (Path library : libraries) {
            Path steamApps = library.resolve("steamapps");
            Path jar = findInLibrary(steamApps, "108600", "ProjectZomboid");
            if (jar != null) return jar;
        }
        for (Path library : libraries) {
            Path jar = findInLibrary(library.resolve("steamapps"), "380870", "Project Zomboid Dedicated Server");
            if (jar != null) return jar;
        }
        throw new IOException("Project Zomboid was not found in Steam. Set PZ_GAME_JAR or pass -Dpz.game.jar=<path to projectzomboid.jar>.");
    }

    private static LinkedHashSet<Path> steamRoots() throws IOException, InterruptedException {
        var roots = new LinkedHashSet<Path>();
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        Path home = Path.of(System.getProperty("user.home"));
        if (os.startsWith("windows")) {
            var registry = new ProcessBuilder("reg.exe", "query", "HKCU\\Software\\Valve\\Steam", "/v", "SteamPath")
                .redirectErrorStream(true).start();
            String result = new String(registry.getInputStream().readAllBytes(), Charset.defaultCharset());
            if (registry.waitFor() == 0) {
                var match = STEAM_PATH.matcher(result);
                if (match.find()) roots.add(Path.of(match.group(1).trim()));
            }
            String programFiles = System.getenv("ProgramFiles(x86)");
            if (programFiles != null) roots.add(Path.of(programFiles, "Steam"));
        } else if (os.startsWith("mac")) {
            roots.add(home.resolve("Library/Application Support/Steam"));
        } else {
            roots.add(home.resolve(".local/share/Steam"));
            roots.add(home.resolve(".steam/steam"));
            roots.add(home.resolve(".var/app/com.valvesoftware.Steam/.local/share/Steam"));
        }
        return roots;
    }

    private static Path findInLibrary(Path steamApps, String appId, String folder) throws IOException {
        Path manifest = steamApps.resolve("appmanifest_" + appId + ".acf");
        if (Files.isRegularFile(manifest)) {
            var match = INSTALL_DIR.matcher(Files.readString(manifest));
            if (match.find()) folder = unescape(match.group(1));
        }
        Path install = steamApps.resolve("common").resolve(folder);
        for (String relative : new String[] { JAR, "java/" + JAR, "Project Zomboid.app/Contents/Java/" + JAR }) {
            Path jar = install.resolve(relative);
            if (Files.isRegularFile(jar)) return jar;
        }
        return null;
    }

    private static String unescape(String value) {
        return value.replace("\\\\", "\\");
    }
}
