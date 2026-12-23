package noel;

import static net.kyori.adventure.text.format.NamedTextColor.*;

import io.papermc.paper.event.player.PlayerPickBlockEvent;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Switch;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Pose, casse et allumage des décors de Noël par les administrateurs : menu « /lutins blocs ». */
final class DecoJeu implements Listener {
    private static final int RAYON = 16, RAYON_MAX = 48, HAUTEUR_MAX = 24;
    private static final String LUMIERE = "minecraft:light[level=7,waterlogged=false]";

    private final JavaPlugin plugin;
    private final Predicate<Player> admin;
    private final DecoTable table = DecoTable.commune();
    private final NamespacedKey marque;
    private final File fichier;
    /** Lumières ambiantes posées par le plugin, « monde x y z » : on ne retire que celles-là. */
    private final Set<String> lumieres = new LinkedHashSet<>();

    DecoJeu(JavaPlugin plugin, Predicate<Player> admin) {
        this.plugin = plugin;
        this.admin = admin;
        marque = new NamespacedKey(plugin, "deco");
        fichier = new File(plugin.getDataFolder(), "decos-lumieres.yml");
        lumieres.addAll(YamlConfiguration.loadConfiguration(fichier).getStringList("lumieres"));
    }

    // ---------- commande et menu ----------
    void commande(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("À faire en jeu."); return; }
        if (!admin.test(p)) { p.sendMessage("Accès réservé aux administrateurs des lutins."); return; }
        if (args.length == 1) {
            if (ici(p.getWorld())) ouvrir(p);
            else p.sendMessage(Component.text(REFUS, RED));
            return;
        }
        boolean allumer = args[1].equalsIgnoreCase("allumer");
        if (!allumer && !args[1].equalsIgnoreCase("eteindre") || args.length > 3) {
            p.sendMessage("/lutins blocs [allumer|eteindre] [rayon]");
            return;
        }
        int rayon = RAYON;
        if (args.length == 3) {
            try { rayon = Math.clamp(Integer.parseInt(args[2]), 1, RAYON_MAX); }
            catch (NumberFormatException e) { p.sendMessage("Le rayon est un nombre de blocs (1 à " + RAYON_MAX + ")."); return; }
        }
        basculerEtDire(p, allumer, rayon);
    }
    private static final String REFUS = "Les décors de Noël ne se posent que dans le monde de Noël.";
    /** Monde autorisé : « village.monde » s'il est réglé, sinon « monde ». Ni l'un ni l'autre : aucune pose. */
    private boolean ici(World monde) {
        var config = plugin.getConfig();
        var nom = config.getString("village.monde", "");
        if (nom.isBlank()) nom = config.getString("monde", "");
        return !nom.isBlank() && monde.getName().equals(nom);
    }
    List<String> completer(String[] args) {
        return args.length == 2 ? new ArrayList<>(List.of("allumer", "eteindre")) : new ArrayList<>();
    }
    private void basculerEtDire(Player p, boolean allumer, int rayon) {
        if (!ici(p.getWorld())) { p.sendMessage(Component.text(REFUS, RED)); return; }
        int n = basculer(p.getLocation().getBlock(), rayon, allumer);
        p.sendMessage(n + (allumer ? " décor(s) allumé(s)" : " décor(s) éteint(s)") + " dans un rayon de " + rayon + " blocs.");
    }

    private final class Menu implements InventoryHolder {
        final Inventory inv = Bukkit.createInventory(this, 27, Component.text("Lutins • Décors de Noël"));
        final List<String> objets = new ArrayList<>();
        @Override public Inventory getInventory() { return inv; }
    }
    private static final int ALLUMER = 21, ETEINDRE = 22, FERMER = 26;

    private void ouvrir(Player p) {
        var menu = new Menu();
        for (var o : table.objets()) {
            menu.inv.setItem(menu.objets.size(), objet(o.id(), 1));
            menu.objets.add(o.id());
        }
        menu.inv.setItem(ALLUMER, bouton(Material.LANTERN, "Allumer autour de moi", "Rayon " + RAYON + " blocs"));
        menu.inv.setItem(ETEINDRE, bouton(Material.SOUL_LANTERN, "Éteindre autour de moi", "Rayon " + RAYON + " blocs"));
        menu.inv.setItem(FERMER, bouton(Material.BARRIER, "Fermer", "Clic sur un décor : 16 exemplaires"));
        p.openInventory(menu.inv);
    }
    private ItemStack bouton(Material m, String titre, String aide) {
        var stack = new ItemStack(m);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text(titre, GOLD));
        meta.lore(List.of(Component.text(aide, GRAY)));
        stack.setItemMeta(meta);
        return stack;
    }
    /** Objet marqué : un papier habillé par le pack, qui ne pose rien tout seul. */
    ItemStack objet(String id, int nombre) {
        var o = table.objet(id);
        var stack = new ItemStack(Material.PAPER, nombre);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text(o.nom(), GOLD).decoration(TextDecoration.ITALIC, false));
        meta.setItemModel(new NamespacedKey("noel", "deco/" + id));
        meta.lore(List.of(Component.text(o.guirlande() ? "Clic contre un mur ; accroupi : sans angle" : "Clic pour poser", GRAY)));
        meta.getPersistentDataContainer().set(marque, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }
    private String lireObjet(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        var id = stack.getItemMeta().getPersistentDataContainer().get(marque, PersistentDataType.STRING);
        return id == null || table.objet(id) == null ? null : id;
    }

    @EventHandler public void clicMenu(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !admin.test(p)) return;
        if (!ici(p.getWorld())) { p.closeInventory(); return; }
        int slot = e.getRawSlot();
        if (slot >= 0 && slot < menu.objets.size()) p.getInventory().addItem(objet(menu.objets.get(slot), 16));
        else if (slot == ALLUMER || slot == ETEINDRE) basculerEtDire(p, slot == ALLUMER, RAYON);
        else if (slot == FERMER) p.closeInventory();
    }
    @EventHandler public void glisser(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ---------- pose ----------
    private static final BlockFace[] COTES = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};

    @EventHandler(priority = EventPriority.HIGH) public void poser(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() == null) return;
        var id = lireObjet(e.getItem());
        if (id == null || e.useItemInHand() == Event.Result.DENY) return;
        var p = e.getPlayer();
        var clic = e.getClickedBlock();
        if (!p.isSneaking() && (clic.getState() instanceof InventoryHolder || clic.getBlockData() instanceof Openable
                || clic.getBlockData() instanceof Switch)) return;      // coffre, porte, levier : usage normal
        e.setCancelled(true);
        if (!admin.test(p)) {
            p.sendActionBar(Component.text("Seuls les administrateurs des lutins posent ces décors.", RED));
            return;
        }
        if (!ici(clic.getWorld())) {                                 // même pour un admin : rien, l'objet reste en main
            p.sendActionBar(Component.text(REFUS, RED));
            return;
        }
        var cible = clic.isReplaceable() ? clic : clic.getRelative(e.getBlockFace());
        if (!cible.isReplaceable() || cible.isLiquid()) return;
        poser(cible, id, e.getBlockFace(), p.getLocation().getYaw(), p.isSneaking());
        if (p.getGameMode() != GameMode.CREATIVE) e.getItem().setAmount(e.getItem().getAmount() - 1);
        cible.getWorld().playSound(cible.getLocation().add(.5, .5, .5), Sound.BLOCK_WOOL_PLACE, 1f, 1.2f);
        p.swingHand(e.getHand());
    }
    /** Pose l'objet éteint, état exact et sans physique. Rend l'état posé. */
    String poser(Block cible, String id, BlockFace face, float yaw, boolean accroupi) {
        var forme = "bloc";
        int rotation = 0;
        if (table.objet(id).guirlande()) {
            var solide = new boolean[4];
            var plein = new boolean[4];
            for (int d = 0; d < 4; d++) {
                var type = cible.getRelative(COTES[d]).getType();
                solide[d] = type.isSolid();
                plein[d] = type.isOccluding();
            }
            var choix = DecoPose.guirlande(Arrays.asList(COTES).indexOf(face), solide, plein, yaw, accroupi);
            forme = choix.forme();
            rotation = choix.rotation();
        }
        var etat = table.etat(id, forme, rotation, false);
        cible.setBlockData(Bukkit.createBlockData(etat), false);
        return etat;
    }
    // ---------- casse et clic molette ----------
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void casser(BlockBreakEvent e) {
        if (casser(e.getBlock(), e.getPlayer().getGameMode() != GameMode.CREATIVE)) e.setCancelled(true);
    }
    /** Retire un décor sans toucher à ses voisins et rend l'objet spécial. Faux si ce n'est pas un décor. */
    boolean casser(Block bloc, boolean rendre) {
        var etat = table.lire(bloc.getBlockData().getAsString());
        if (etat == null) return false;
        bloc.setType(Material.AIR, false);
        var centre = bloc.getLocation().add(.5, .5, .5);
        bloc.getWorld().playSound(centre, Sound.BLOCK_WOOL_BREAK, 1f, 1.2f);
        if (rendre) bloc.getWorld().dropItemNaturally(centre, objet(etat.objet().id(), 1));
        return true;
    }
    @EventHandler(ignoreCancelled = true) public void molette(PlayerPickBlockEvent e) {
        var p = e.getPlayer();
        if (p.getGameMode() != GameMode.CREATIVE || !admin.test(p) || !ici(p.getWorld())) return;
        var etat = table.lire(e.getBlock().getBlockData().getAsString());
        if (etat == null) return;
        e.setCancelled(true);
        var inv = p.getInventory();
        for (int i = 0; i < 9; i++)
            if (etat.objet().id().equals(lireObjet(inv.getItem(i)))) { inv.setHeldItemSlot(i); return; }
        int libre = inv.getHeldItemSlot();
        for (int i = 0; i < 9; i++) if (inv.getItem(i) == null) { libre = i; break; }
        inv.setItem(libre, objet(etat.objet().id(), 1));
        inv.setHeldItemSlot(libre);
    }

    // ---------- allumer, éteindre ----------
    /** Allume ou éteint les décors des chunks chargés autour d'un bloc, avec la lumière ambiante des boules. */
    int basculer(Block centre, int rayon, boolean allumer) {
        var monde = centre.getWorld();
        int hauteur = Math.min(rayon, HAUTEUR_MAX), n = 0;
        var boules = new ArrayList<DecoPose.Pos>();
        for (int x = centre.getX() - rayon; x <= centre.getX() + rayon; x++)
            for (int z = centre.getZ() - rayon; z <= centre.getZ() + rayon; z++) {
                if (!monde.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = Math.max(monde.getMinHeight(), centre.getY() - hauteur);
                     y <= Math.min(monde.getMaxHeight() - 1, centre.getY() + hauteur); y++) {
                    var bloc = monde.getBlockAt(x, y, z);
                    if (bloc.getType() != Material.TRIPWIRE) continue;
                    var etat = table.lire(bloc.getBlockData().getAsString());
                    if (etat == null || !etat.objet().lumiere()) continue;
                    if (allumer && etat.objet().boule()) boules.add(new DecoPose.Pos(x, y, z));
                    if (etat.allume() == allumer) continue;
                    bloc.setBlockData(Bukkit.createBlockData(
                            table.etat(etat.objet().id(), etat.forme(), etat.rotation(), allumer)), false);
                    n++;
                }
            }
        var prefixe = monde.getName() + ' ';
        if (allumer) {
            var deja = new ArrayList<DecoPose.Pos>();
            for (var l : lumieres) if (l.startsWith(prefixe)) deja.add(position(l.substring(prefixe.length())));
            for (var p : DecoPose.ambiance(boules, deja, p -> monde.isChunkLoaded(p.x() >> 4, p.z() >> 4)
                    && monde.getBlockAt(p.x(), p.y(), p.z()).getType().isAir())) {
                monde.getBlockAt(p.x(), p.y(), p.z()).setBlockData(Bukkit.createBlockData(LUMIERE), false);
                lumieres.add(prefixe + p.x() + ' ' + p.y() + ' ' + p.z());
            }
        } else {
            lumieres.removeIf(l -> {
                if (!l.startsWith(prefixe)) return false;
                var p = position(l.substring(prefixe.length()));
                // deux blocs de marge : la lumière d'une boule du bord de la zone
                if (Math.abs(p.x() - centre.getX()) > rayon + 2 || Math.abs(p.z() - centre.getZ()) > rayon + 2
                        || Math.abs(p.y() - centre.getY()) > hauteur + 2) return false;
                var bloc = monde.getBlockAt(p.x(), p.y(), p.z());
                if (bloc.getType() == Material.LIGHT) bloc.setType(Material.AIR, false);
                return true;
            });
        }
        enregistrer();
        return n;
    }
    /** Une boule vient de s'allumer pour la nuit : lumière douce à côté, sauf s'il y en a déjà une assez proche. */
    void eclairer(Block bloc) {
        var etat = table.lire(bloc.getBlockData().getAsString());
        if (etat == null || !etat.objet().boule()) return;
        var monde = bloc.getWorld();
        var prefixe = monde.getName() + ' ';
        var deja = new ArrayList<DecoPose.Pos>();
        for (var l : lumieres) if (l.startsWith(prefixe)) deja.add(position(l.substring(prefixe.length())));
        var neuves = DecoPose.ambiance(List.of(new DecoPose.Pos(bloc.getX(), bloc.getY(), bloc.getZ())), deja,
                p -> monde.isChunkLoaded(p.x() >> 4, p.z() >> 4) && monde.getBlockAt(p.x(), p.y(), p.z()).getType().isAir());
        if (neuves.isEmpty()) return;
        // Notée sur le disque avant d'être posée : une coupure ne laisse pas de lumière oubliée.
        for (var p : neuves) lumieres.add(prefixe + p.x() + ' ' + p.y() + ' ' + p.z());
        enregistrer();
        for (var p : neuves) monde.getBlockAt(p.x(), p.y(), p.z()).setBlockData(Bukkit.createBlockData(LUMIERE), false);
    }
    /** Retire toutes les lumières douces de ce monde. */
    void assombrir(World monde) {
        var prefixe = monde.getName() + ' ';
        boolean change = lumieres.removeIf(l -> {
            if (!l.startsWith(prefixe)) return false;
            var p = position(l.substring(prefixe.length()));
            var bloc = monde.getBlockAt(p.x(), p.y(), p.z());
            if (bloc.getType() == Material.LIGHT) bloc.setType(Material.AIR, false);
            return true;
        });
        if (change) enregistrer();
    }
    private static DecoPose.Pos position(String s) {
        var c = s.split(" ");
        return new DecoPose.Pos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
    }
    private void enregistrer() {
        var yml = new YamlConfiguration();
        yml.set("lumieres", new ArrayList<>(lumieres));
        try { yml.save(fichier); }
        catch (IOException e) { plugin.getLogger().warning("Lumières des décors non enregistrées : " + e); }
    }
}
