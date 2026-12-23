package noel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * États de blocs des décors de Noël (resources/decos.tsv), sans dépendance à Bukkit.
 * Les états se donnent comme BlockData.getAsString() ; l'ordre des propriétés est indifférent.
 */
public final class DecoTable {
    /** Objet à poser : une entrée du menu. */
    public record Objet(String id, String nom, String categorie) {
        public boolean guirlande() { return categorie.equals("guirlande"); }
        public boolean boule() { return categorie.equals("boule"); }
        /** Les cadeaux ne s'allument pas. */
        public boolean lumiere() { return guirlande() || boule(); }
    }
    /** Ce que représente un bloc posé. forme : droit, angle ou bloc. */
    public record Etat(Objet objet, String forme, int rotation, boolean allume) {}
    private record Paire(String eteint, String allume) {}

    private static DecoTable commune;
    private int version;
    private final Map<String, Objet> objets = new LinkedHashMap<>();
    private final Map<String, Paire> paires = new HashMap<>();
    private final Map<String, Etat> etats = new HashMap<>();
    /** Autres états d'une même pièce : allumer ou éteindre garde la même famille. */
    private final Map<String, Paire> jumeaux = new HashMap<>();

    /** Table embarquée dans le plugin. */
    public static synchronized DecoTable commune() {
        if (commune == null) {
            try (var in = DecoTable.class.getResourceAsStream("/decos.tsv")) {
                if (in == null) throw new IllegalStateException("decos.tsv absent du plugin");
                commune = new DecoTable(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return commune;
    }

    DecoTable(BufferedReader lecteur) throws IOException {
        for (String ligne; (ligne = lecteur.readLine()) != null; ) {
            if (ligne.startsWith("# version ")) version = Integer.parseInt(ligne.substring(10).strip());
            if (ligne.isBlank() || ligne.startsWith("#")) continue;
            var c = ligne.split("\t");
            var objet = objets.computeIfAbsent(c[0], id -> new Objet(id, c[1], c[2]));
            int rotation = Integer.parseInt(c[4]);
            if (paires.put(cleObjet(c[0], c[3], rotation), new Paire(c[5], c[6])) != null)
                throw new IOException("Pièce en double : " + ligne);
            var eteint = new Etat(objet, c[3], rotation, false);
            var allume = new Etat(objet, c[3], rotation, true);
            if (etats.put(cle(c[5]), eteint) != null) throw new IOException("État en double : " + c[5]);
            if (!c[5].equals(c[6]) && etats.put(cle(c[6]), allume) != null)
                throw new IOException("État en double : " + c[6]);
            // autres états montrant la même pièce (une boule tournée d'un quart de tour)
            if (c.length > 7 && (etats.put(cle(c[7]), eteint) != null || etats.put(cle(c[8]), allume) != null))
                throw new IOException("État en double : " + ligne);
            if (c.length > 7) {
                var paire = new Paire(c[7], c[8]);
                jumeaux.put(cle(c[7]), paire);
                jumeaux.put(cle(c[8]), paire);
            }
        }
    }

    /** Numéro de la table : les états d'une autre version ne sont pas reconnus. */
    public int version() { return version; }
    public Collection<Objet> objets() { return Collections.unmodifiableCollection(objets.values()); }
    public Objet objet(String id) { return objets.get(id); }

    /** État complet à poser, ou null si cette pièce n'existe pas. */
    public String etat(String objet, String forme, int rotation, boolean allume) {
        var p = paires.get(cleObjet(objet, forme, rotation));
        return p == null ? null : allume ? p.allume() : p.eteint();
    }
    /** Ce qu'est ce bloc, ou null si ce n'est pas un décor du plugin. */
    public Etat lire(String bloc) { return etats.get(cle(bloc)); }
    /** « Ce bloc est-il une lumière du plugin ? » : guirlande ou boule, éteinte ou allumée. */
    public boolean estLumiere(String bloc) {
        var e = lire(bloc);
        return e != null && e.objet().lumiere();
    }
    /** État allumé correspondant, ou null si le bloc n'est pas une lumière du plugin. */
    public String allumer(String bloc) { return basculer(bloc, true); }
    /** État éteint correspondant, ou null si le bloc n'est pas une lumière du plugin. */
    public String eteindre(String bloc) { return basculer(bloc, false); }
    private String basculer(String bloc, boolean allume) {
        var jumeau = jumeaux.get(cle(bloc));
        if (jumeau != null) return allume ? jumeau.allume() : jumeau.eteint();
        var e = lire(bloc);
        return e == null || !e.objet().lumiere() ? null : etat(e.objet().id(), e.forme(), e.rotation(), allume);
    }

    private static String cleObjet(String objet, String forme, int rotation) { return objet + '/' + forme + '/' + rotation; }
    static String cle(String bloc) {
        var s = bloc.startsWith("minecraft:") ? bloc.substring(10) : bloc;
        int i = s.indexOf('[');
        if (i < 0) return s;
        var props = s.substring(i + 1, s.length() - 1).split(",");
        Arrays.sort(props);
        return s.substring(0, i) + '[' + String.join(",", props) + ']';
    }
}
