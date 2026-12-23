package noel;

import java.util.*;
import java.util.function.Predicate;

/** Choix de la pièce à poser et place de la lumière ambiante, sans dépendance à Bukkit. */
public final class DecoPose {
    private DecoPose() {}

    /** Directions dans l'ordre : nord, est, sud, ouest. */
    public static final int NORD = 0, EST = 1, SUD = 2, OUEST = 3;
    public record Choix(String forme, int rotation) {}
    public record Pos(int x, int y, int z) {
        /** En pas, comme la lumière du jeu : elle perd un niveau à chaque pas. */
        int distance(Pos o) { return Math.abs(x - o.x) + Math.abs(y - o.y) + Math.abs(z - o.z); }
    }

    /** Direction vers laquelle regarde un joueur (yaw Minecraft : 0 = sud, 90 = ouest). */
    public static int regard(float yaw) {
        return switch (Math.floorMod(Math.round(yaw / 90f), 4)) {
            case 0 -> SUD;
            case 1 -> OUEST;
            case 2 -> NORD;
            default -> EST;
        };
    }

    /**
     * @param face     face cliquée : 0 à 3 pour les côtés (nord, est, sud, ouest), -1 pour dessus ou dessous
     * @param solide   voisins solides de la case visée, par direction
     * @param plein    voisins en bloc plein, par direction (seuls ceux-là font un angle)
     * @param accroupi force une pièce droite
     */
    public static Choix guirlande(int face, boolean[] solide, boolean[] plein, float yaw, boolean accroupi) {
        int regard = regard(yaw), mur = -1;
        if (face >= 0) mur = (face + 2) % 4;                       // le bloc cliqué est derrière la guirlande
        else if (solide[regard]) mur = regard;
        else for (int d = 0; d < 4 && mur < 0; d++) if (solide[d]) mur = d;
        if (mur < 0) mur = regard;
        if (!accroupi) {
            int gauche = (mur + 3) % 4, droite = (mur + 1) % 4, cote = -1;
            if (plein[gauche] && plein[droite]) cote = droite == regard ? droite : gauche;
            else if (plein[gauche]) cote = gauche;
            else if (plein[droite]) cote = droite;
            if (cote >= 0) return new Choix("angle", rotationAngle(mur, cote));
        }
        return new Choix("droit", mur * 90);
    }

    /** Angles : nord+ouest 0, nord+est 90, sud+est 180, sud+ouest 270. */
    private static int rotationAngle(int a, int b) {
        int nordSud = a % 2 == 0 ? a : b, estOuest = a % 2 == 0 ? b : a;
        if (nordSud == NORD) return estOuest == OUEST ? 0 : 90;
        return estOuest == EST ? 180 : 270;
    }

    private static final int[][] AUTOUR = {{0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0},
            {0, 0, 2}, {0, 0, -2}, {2, 0, 0}, {-2, 0, 0}, {0, 2, 0}};
    /** Portée d'une lumière ambiante : une boule à cette distance ou moins n'en demande pas d'autre. */
    static final int PORTEE = 4;

    /** Nouvelles cases de lumière pour éclairer ces boules, en tenant compte des lumières déjà posées. */
    public static List<Pos> ambiance(Collection<Pos> boules, Collection<Pos> deja, Predicate<Pos> libre) {
        var toutes = new ArrayList<>(deja);
        var neuves = new ArrayList<Pos>();
        var triees = new ArrayList<>(boules);
        triees.sort(Comparator.<Pos>comparingInt(Pos::y).thenComparingInt(Pos::x).thenComparingInt(Pos::z));
        for (var b : triees) {
            if (toutes.stream().anyMatch(l -> l.distance(b) <= PORTEE)) continue;
            for (var d : AUTOUR) {
                var p = new Pos(b.x() + d[0], b.y() + d[1], b.z() + d[2]);
                if (libre.test(p)) {
                    toutes.add(p);
                    neuves.add(p);
                    break;
                }
            }
        }
        return neuves;
    }
}
