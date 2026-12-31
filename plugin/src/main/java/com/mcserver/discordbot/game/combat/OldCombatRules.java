package com.mcserver.discordbot.game.combat;

import java.util.Map;

/** How fighting worked before Minecraft 1.9, compared with now. Pure. */
final class OldCombatRules {

    private static final Map<String, Double> OLD_SWORD = Map.of("WOODEN", 5.0, "GOLDEN", 5.0, "STONE", 6.0, "COPPER", 6.0, "IRON", 7.0, "DIAMOND", 8.0, "NETHERITE", 9.0);
    private static final Map<String, Double> NEW_SWORD = Map.of("WOODEN", 4.0, "GOLDEN", 4.0, "STONE", 5.0, "COPPER", 5.0, "IRON", 6.0, "DIAMOND", 7.0, "NETHERITE", 8.0);
    private static final Map<String, Double> OLD_AXE = Map.of("WOODEN", 4.0, "GOLDEN", 4.0, "STONE", 5.0, "COPPER", 5.0, "IRON", 6.0, "DIAMOND", 7.0, "NETHERITE", 8.0);
    private static final Map<String, Double> NEW_AXE = Map.of("WOODEN", 7.0, "GOLDEN", 7.0, "STONE", 9.0, "COPPER", 9.0, "IRON", 9.0, "DIAMOND", 9.0, "NETHERITE", 10.0);

    private OldCombatRules() { }

    /** What the damage of a hit is multiplied with. 1 for everything that is no sword and no axe. */
    static double times(String weapon) {
        int end = weapon.lastIndexOf('_');
        if (end < 0) return 1;
        String made = weapon.substring(0, end);
        Map<String, Double> before = weapon.endsWith("_SWORD") ? OLD_SWORD : weapon.endsWith("_AXE") ? OLD_AXE : null;
        if (before == null || !before.containsKey(made)) return 1;
        return before.get(made) / (weapon.endsWith("_SWORD") ? NEW_SWORD : NEW_AXE).get(made);
    }

    /** A spear works as it does today: without the wait between its jabs, Lunge would carry a player through the air for good. */
    static boolean keepsPace(String weapon) {
        return weapon.endsWith("_SPEAR");
    }

    /** What 1.8 adds for Sharpness (1.25 a level) beyond what the server already added (0.5 a level and 0.5). */
    static double sharpness(int level) {
        return level <= 0 ? 0 : 1.25 * level - (0.5 * level + 0.5);
    }

    /** A raised sword takes half of a hit, less half a heart point. */
    static double blocked(double damage) {
        return damage <= 1 ? damage : (1 + damage) * 0.5;
    }

    /**
     * The speed a player has after a melee hit, as 1.8 counted it: half of what they had, pushed away from the attacker
     * and up, and then once more along the attacker's view for a sprint and each level of Knockback.
     *
     * @param dx    attacker's x less the victim's, {@code dz} likewise
     * @param extra Knockback level, plus one for a sprinting attacker
     * @param yaw   the attacker's view in degrees
     * @return x, y and z
     */
    static double[] knockback(double vx, double vy, double vz, double dx, double dz, int extra, float yaw, double resistance) {
        double keep = Math.max(0, 1 - resistance);
        double x = vx / 2;
        double y = Math.min(0.4, vy / 2 + 0.4);
        double z = vz / 2;
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far > 1.0E-4) {
            x -= dx / far * 0.4 * keep;
            z -= dz / far * 0.4 * keep;
        }
        if (extra > 0) {
            double angle = Math.toRadians(yaw);
            x -= Math.sin(angle) * extra * 0.5 * keep;
            y += 0.1;
            z += Math.cos(angle) * extra * 0.5 * keep;
        }
        return new double[] {x, y, z};
    }
}
