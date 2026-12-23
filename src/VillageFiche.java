package noel;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Sheet of a fighting style, on the whole screen: what it is for, what it gives, what it costs, which keys. */
final class VillageFiche {
    private VillageFiche(){}
    /** Figures in force, in percent, seconds and blocks. */
    record Chiffres(int tier,int protection,int parry,int tankLess,int moreTaken,int tauntRadius,int tauntSeconds,int tauntRecharge){}
    record Texte(String icon,String goal,List<String> gives,List<String> costs,List<String> keys){}

    static Texte texte(VillageEquipement.Style style,Chiffres c){
        String armor="Armure du tier : "+VillageEquipement.armorName(c.tier());
        return switch(style){
            case NORMAL -> new Texte("IRON_SWORD","Minecraft comme d'habitude. Le plus simple pour commencer.",
                List.of(armor,"Deux armes de mêlée, un arc ou une arbalète, un bouclier"),
                List.of("Aucun malus"),
                List.of("Clic gauche : frapper","Clic droit : lever le bouclier ou tirer"));
            case TANK -> new Texte("SHIELD","Encaisser et garder les lutins sur toi pour protéger les autres.",
                List.of(armor+", avec Protection "+roman(c.protection()),c.parry()+" % des coups reçus de face sont parés tout seuls",
                    "Les lutins t'attaquent en priorité","Provocation : ceux à moins de "+c.tauntRadius()+" blocs t'attaquent pendant "+c.tauntSeconds()+" s"),
                List.of(c.tankLess()+" % de dégâts en moins (effet Faiblesse)","Une seule arme, pas d'arc, bouclier obligatoire","L'assassin et le traqueur ignorent la provocation"),
                List.of("Clic droit : lever le bouclier","Maj + clic droit : provocation, toutes les "+c.tauntRecharge()+" s","Le bouclier brille quand elle est prête, sinon sa barre se remplit"));
            case AMBIDEXTRE -> new Texte("GOLDEN_AXE","Faire le plus de dégâts possible, sans se faire toucher.",
                List.of(armor,"Une arme dans chaque main, qui frappe à pleine force","L'arme de gauche ne repousse pas les lutins","Un arc ou une arbalète"),
                List.of(c.moreTaken()+" % de dégâts reçus en plus","Pas de bouclier"),
                List.of("Clic gauche : arme de droite","Clic droit : arme de gauche. Garde le bouton enfoncé, elle frappe toute seule","Le voile sur son icône montre sa recharge"));
        };
    }
    private static String roman(int n){return switch(n){case 0 -> "0";case 1 -> "I";case 2 -> "II";case 3 -> "III";default -> "IV";};}

    static void show(Player p,VillageEquipement.Style style,Chiffres c,boolean chosen,Runnable choose,Runnable back){
        var t=texte(style,c);
        var material=Material.matchMaterial(t.icon());
        var body=new ArrayList<DialogBody>();
        body.add(DialogBody.item(ItemStack.of(material==null?Material.PAPER:material)).showTooltip(false).build());
        body.add(DialogBody.plainMessage(Component.text(t.goal(),NamedTextColor.WHITE),320));
        body.add(part("BONUS",t.gives(),NamedTextColor.GREEN));
        body.add(part("MALUS",t.costs(),NamedTextColor.RED));
        body.add(part("TOUCHES",t.keys(),NamedTextColor.AQUA));
        var base=DialogBase.builder(Component.text("Rôle : "+style.label,NamedTextColor.GOLD)).canCloseWithEscape(true).pause(false)
            .afterAction(DialogBase.DialogAfterAction.CLOSE).body(body).build();
        var type=DialogType.confirmation(button(chosen?"Garder ce rôle":"Choisir ce rôle",choose),button("Retour",back));
        p.showDialog(Dialog.create(b->b.empty().base(base).type(type)));
    }
    private static DialogBody part(String title,List<String> lines,NamedTextColor color){
        var text=Component.text().append(Component.text(title,color));
        for(var line:lines)text.append(Component.newline()).append(Component.text(line,NamedTextColor.GRAY));
        return DialogBody.plainMessage(text.build(),320);
    }
    private static ActionButton button(String label,Runnable then){
        return ActionButton.builder(Component.text(label)).width(150)
            .action(DialogAction.customClick((view,who)->then.run(),ClickCallback.Options.builder().uses(1).lifetime(java.time.Duration.ofMinutes(10)).build())).build();
    }
}
