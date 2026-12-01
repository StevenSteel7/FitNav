package dev.fitnav.bridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Host-JVM checks; compile with the Android SDK jar, without calling its stub methods. */
public final class F3aInstallerSmokeTest {
    private static final String METADATA = "fitnav;FFFFFF;0FA3A0;Fit Nav;Fit Nav;" + "A5".repeat(128);
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private interface Operation { void run() throws IOException; }
    private static void refuses(Operation operation, String message) throws IOException {
        try { operation.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError(message);
    }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.ISO_8859_1); }
    private static String index(String text) throws IOException {
        return new String(F3aInstaller.updateF3aIndex(bytes(text), METADATA), StandardCharsets.ISO_8859_1);
    }
    public static void main(String[] args) throws Exception {
        byte[] app = Files.readAllBytes(Path.of(args[0]));
        F3aInstaller.validateF3a(app);
        byte[] corrupt = app.clone();corrupt[64] ^= 1;
        refuses(() -> F3aInstaller.validateF3a(corrupt), "Damaged app CRC was accepted");
        refuses(() -> F3aInstaller.validateF3a(new byte[0]), "Truncated app was accepted");
        byte[] legacy = Files.readAllBytes(Path.of(args[1]));
        refuses(() -> F3aInstaller.validateF3a(legacy), "Legacy F3X was accepted as F3A");

        String artwork = "dice;C8F0D8;107048;Dados;Dice;" + "F".repeat(256) + "\n";
        String updated = index(artwork);
        check(updated.startsWith(artwork), "Manager artwork or another app was changed");
        check(updated.contains("fitnav;"), "Fit Nav was not added");
        check(updated.endsWith(METADATA + "\n"), "The app's icon metadata was not published");
        check(index("fitnav;B0D4F8;305AAC;Fit Nav;Fit Nav\n").equals(METADATA + "\n"),
                "Repair did not upgrade a legacy icon-less entry");
        String changed = METADATA.replace("A5", "5A");
        check(new String(F3aInstaller.updateF3aIndex(bytes(updated), changed), StandardCharsets.ISO_8859_1)
                        .equals(artwork + changed + "\n"), "An app update did not replace its old icon");
        check(index(updated).equals(updated), "Repeated repair changed the app index");
        check(index(updated + "fitnav;FFFFFF;000000;Duplicate;Duplicate\n").equals(updated),
                "Repair retained a duplicate Fit Nav entry");
        StringBuilder full = new StringBuilder();
        for (int i=0;i<12;i++) full.append("app").append(i).append(";FFFFFF;000000;App;App\n");
        refuses(() -> index(full.toString()), "Installer exceeded the 12-app capacity");
        String fullWithFitNav = full.toString().replace("app0;", "fitnav;");
        check(index(fullWithFitNav).equals(METADATA + "\n" + fullWithFitNav.substring(fullWithFitNav.indexOf('\n')+1)),
                "Repair changed another app or rejected a full Apps folder");
        refuses(() -> F3aInstaller.updateF3aIndex(bytes(artwork), "broken"), "Malformed icon metadata was accepted");
        refuses(() -> index("#".repeat(4601)), "Oversized index was accepted");
        System.out.println("F3A installer: valid app, CRC/format rejection, Manager icon preservation, idempotent repair, duplicates and capacity passed");
    }
}
