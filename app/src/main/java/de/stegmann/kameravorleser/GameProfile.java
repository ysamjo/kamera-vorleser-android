package de.stegmann.kameravorleser;

/** Story-Erkennungszonen pro Spielkontext. Wirkt nur auf `isInStoryRegion`-Ergebnisse. */
final class GameProfile {
    /** Pokopia-Zone inkl. Handheld-Winkel/Abstand; graue Menüs bleiben durch Namensschild-Pflicht still. */
    static final GameProfile POKOPIA = new GameProfile(0.10f, 0.90f, 0.54f, 0.98f, 0.44f, true);
    /** Weitere Spiele mit Sprechblasen in der unteren Hälfte, z. B. Zelda Ocarina of Time. */
    static final GameProfile GENERIC_LOWER_THIRD = new GameProfile(0.08f, 0.92f, 0.45f, 0.98f, 0.35f, false);

    private final float minCenterX, maxCenterX, minCenterY, maxCenterY, minCompanionY;
    private final boolean grayNeedsSpeakerLabel;

    private GameProfile(float minCenterX, float maxCenterX, float minCenterY, float maxCenterY,
            float minCompanionY, boolean grayNeedsSpeakerLabel) {
        this.minCenterX = minCenterX;
        this.maxCenterX = maxCenterX;
        this.minCenterY = minCenterY;
        this.maxCenterY = maxCenterY;
        this.minCompanionY = minCompanionY;
        this.grayNeedsSpeakerLabel = grayNeedsSpeakerLabel;
    }

    boolean inZone(float centerX, float centerY) {
        return centerX >= minCenterX && centerX <= maxCenterX
                && centerY >= minCenterY && centerY <= maxCenterY;
    }

    /** Erweitert die Story-Zone nach oben für Zeilen direkt über einer bestätigten Dialogzeile. */
    boolean inCompanionZone(float centerX, float centerY) {
        return centerX >= minCenterX && centerX <= maxCenterX
                && centerY >= minCompanionY && centerY <= maxCenterY;
    }

    /** Overlap-/HUD-Regeln in MainActivity greifen weiterhin, auch im generischen Profil. */
    boolean grayNeedsSpeakerLabel() {
        return grayNeedsSpeakerLabel;
    }
}
