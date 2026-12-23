package noel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** À lancer depuis la racine du projet, avec « resources » dans le classpath. */
public final class DecoTest {
    public static void main(String[] args) throws IOException {
        table();
        orientation();
        ambiance();
        System.out.println("DecoTest : OK");
    }

    private static void table() throws IOException {
        var t = DecoTable.commune();
        assert t.objets().size() == 19 && t.version() == 2 : t.objets().size();
        var pack = Files.readString(Path.of("assets/minecraft/blockstates/tripwire.json"));
        int pieces = 0;
        for (var ligne : Files.readAllLines(Path.of("resources/decos.tsv"), StandardCharsets.UTF_8)) {
            if (ligne.startsWith("#")) continue;
            var c = ligne.split("\t");
            pieces++;
            var o = t.objet(c[0]);
            int rot = Integer.parseInt(c[4]);
            for (int i = 0; i < c.length - 5; i++) {
                var etat = c[5 + i];
                boolean on = i % 2 == 1;
                var lu = t.lire(etat);
                assert lu != null && lu.objet() == o && lu.forme().equals(c[3]) && lu.rotation() == rot : ligne;
                assert t.estLumiere(etat) == o.lumiere() : ligne;
                if (!o.lumiere()) { assert t.allumer(etat) == null && c[5].equals(c[6]); continue; }
                assert lu.allume() == on : ligne;
                // chaque état garde sa famille : une boule tournée revient à son propre état éteint
                int famille = 5 + i / 2 * 2;
                assert t.allumer(etat).equals(c[famille + 1]) && t.eteindre(etat).equals(c[famille]) : ligne;
                assert etat.contains("disarmed=true") : "état d'un piège qui fonctionne : " + etat;
                // le pack affiche bien ce modèle, tourné comme prévu, pour cet état
                var cle = etat.substring(etat.indexOf('[') + 1, etat.length() - 1);
                var m = Pattern.compile('"' + Pattern.quote(cle) + "\":\\{([^}]*)}").matcher(pack);
                assert m.find() : "absent du pack : " + etat;
                var modele = o.guirlande() ? c[0].substring("guirlande_".length()) + '_' + c[3] : c[0];
                assert m.group(1).contains("lumieres/" + modele + (on ? "_on" : "_off") + '"') : etat + " " + m.group(1);
                assert rot == 0 ? !m.group(1).contains("\"y\"") : m.group(1).contains("\"y\":" + rot) : etat + " " + m.group(1);
            }
        }
        assert pieces == 33 : pieces;                                    // 5 cadeaux, 12 boules, 16 guirlandes
        for (var o : t.objets()) assert Files.exists(Path.of("assets/noel/items/deco/" + o.id() + ".json")) : o.id();
        // ordre des propriétés indifférent, blocs ordinaires ignorés
        assert t.lire("red_mushroom_block[west=false,up=false,south=false,north=false,east=false,down=true]") != null;
        assert t.lire("minecraft:red_mushroom_block[down=true,east=true,north=true,south=true,up=true,west=true]") == null;
        assert t.lire("minecraft:tripwire[attached=false,disarmed=false,east=true,north=false,powered=false,south=false,west=true]") == null;
        assert t.lire("minecraft:stone") == null && !t.estLumiere("minecraft:air");
    }

    private static void orientation() {
        boolean[] rien = new boolean[4];
        // clic sur un côté : le mur est à l'opposé de la face cliquée
        for (int face = 0; face < 4; face++) {
            var c = DecoPose.guirlande(face, rien, rien, 0, false);
            assert c.equals(new DecoPose.Choix("droit", (face + 2) % 4 * 90)) : face + " " + c;
        }
        // les quatre angles
        int[][] coins = {{0, 3, 0}, {0, 1, 90}, {2, 1, 180}, {2, 3, 270}};
        for (var coin : coins)
            for (int i = 0; i < 2; i++) {
                int mur = coin[i], autre = coin[1 - i];
                var voisins = new boolean[4];
                voisins[mur] = voisins[autre] = true;
                var c = DecoPose.guirlande((mur + 2) % 4, voisins, voisins, 0, false);
                assert c.equals(new DecoPose.Choix("angle", coin[2])) : Arrays.toString(coin) + " " + c;
                assert DecoPose.guirlande((mur + 2) % 4, voisins, voisins, 0, true).forme().equals("droit");
                // un voisin solide mais pas plein (barrière) ne fait pas d'angle
                var plein = new boolean[4];
                plein[mur] = true;
                assert DecoPose.guirlande((mur + 2) % 4, voisins, plein, 0, false).forme().equals("droit");
            }
        // clic sur le sol : le seul mur voisin, sinon celui qu'on regarde
        var est = new boolean[] {false, true, false, false};
        assert DecoPose.guirlande(-1, est, est, 180, false).equals(new DecoPose.Choix("droit", 90));
        assert DecoPose.guirlande(-1, rien, rien, 180, false).equals(new DecoPose.Choix("droit", 0));
        assert DecoPose.regard(0) == DecoPose.SUD && DecoPose.regard(90) == DecoPose.OUEST
                && DecoPose.regard(-90) == DecoPose.EST && DecoPose.regard(-180) == DecoPose.NORD
                && DecoPose.regard(350) == DecoPose.SUD;
        // niche à trois murs : le côté regardé
        var niche = new boolean[] {true, true, false, true};
        assert DecoPose.guirlande(2, niche, niche, -90, false).rotation() == 90;
        assert DecoPose.guirlande(2, niche, niche, 90, false).rotation() == 0;
    }

    private static void ambiance() {
        var boules = new ArrayList<DecoPose.Pos>();
        for (int x = 0; x < 16; x += 3) boules.add(new DecoPose.Pos(x, 0, 0));
        var neuves = DecoPose.ambiance(boules, List.of(), p -> !boules.contains(p));
        assert neuves.size() == 3 : neuves;    // une lumière pour deux boules espacées de 3
        for (var b : boules) assert neuves.stream().anyMatch(l -> l.distance(b) <= DecoPose.PORTEE) : b;
        // la lumière du jeu perd un niveau par pas : deux boules écartées en diagonale ont chacune la leur
        assert DecoPose.ambiance(List.of(new DecoPose.Pos(0, 0, 0), new DecoPose.Pos(4, 0, 5)), List.of(), p -> true).size() == 2 : "diagonale";
        assert DecoPose.ambiance(boules, neuves, p -> true).isEmpty() : "rallumer n'ajoute rien";
        assert DecoPose.ambiance(boules, List.of(), p -> false).isEmpty() : "aucune place libre";
    }
}
