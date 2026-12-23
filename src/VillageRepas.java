package noel;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Cake;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Eating at the stalls during the event: the right button held on a food gives health little by little. Letting go,
 * walking away or looking elsewhere loses the rest of the portion. Everyone shares the portions, filled up at each tier.
 */
final class VillageRepas {
    enum Food {
        GATEAU("Gâteau","gateau",Material.CAKE,2,2,7),
        BOULANGERIE("Pain chaud","boulangerie",Material.SMOKER,3,3,6),
        MARRONS("Marrons chauds","marrons",Material.FURNACE,4,4,6),
        BOISSONS("Boisson chaude","boissons",Material.WATER_CAULDRON,1,1,6),
        COURGES("Courge","courges",Material.MELON,1,1,10);
        final String label,id;
        final Material block;
        final double hearts,seconds;
        final int portions;
        Food(String label,String id,Material block,double hearts,double seconds,int portions){
            this.label=label;this.id=id;this.block=block;this.hearts=hearts;this.seconds=seconds;this.portions=portions;
        }
        static Food of(Material m){for(var f:values())if(f.block==m)return f;return null;}
    }
    /** Health points given at this tick of a portion: half a heart at a time, the whole portion at its last tick. */
    static int bite(double hearts,int ticks,int tick){
        int all=(int)Math.round(hearts*2);
        return all*Math.min(tick,ticks)/ticks-all*Math.min(tick-1,ticks)/ticks;
    }
    /** A share of 0 or less never closes a stall. */
    static boolean wrecked(int broken,int whole,double share){return share>0 && whole>0 && broken>=share*whole;}

    /** Ticks without a click before the button counts as released: the game repeats it every 4 ticks. */
    private static final int HOLD=10;
    private static final class Meal {
        Food food;Block block;String stock;
        int lastClick,tick,ticks;
        double hearts;
        boolean wasRaised;
    }
    private final Lutins plugin;
    private final World world;
    private final VillageDecor decor;
    private final NamespacedKey slow;
    /** Nobody eats in the workshop: it is a shelter. */
    private final java.util.function.Predicate<Location> shelter;
    /** Stoves of the houses, listed one by one. */
    private Set<Block> houses=Set.of();
    /** Cakes of the map, listed one by one. */
    private Set<Block> known=Set.of();
    /** Portions already eaten at this tier. A cake has its own, a stall shares them between its blocks of the same food. */
    private final Map<String,Integer> eaten=new HashMap<>();
    private final Map<Block,Cake> cakes=new HashMap<>();
    /** Cakes finished by the players. Any other missing cake was broken. */
    private final Set<Block> emptied=new HashSet<>();
    private final Map<UUID,Meal> meals=new HashMap<>();
    private final Map<UUID,Integer> told=new HashMap<>();

    VillageRepas(Lutins plugin,World world,VillageDecor decor,java.util.function.Predicate<Location> shelter){
        this.plugin=plugin;this.world=world;this.decor=decor;this.shelter=shelter;
        slow=new NamespacedKey(plugin,"repas");
    }
    private double setting(String key,double normal,double min,double max){return Math.clamp(plugin.getConfig().getDouble("village.repas."+key,normal),min,max);}
    private double hearts(Food f){return setting(f.id+".coeurs",f.hearts,.5,20);}
    private int ticks(Food f){return (int)Math.round(20*setting(f.id+".secondes",f.seconds,.5,60));}
    private int portions(Food f){return (int)setting(f.id+".parts",f.portions,0,1000);}
    boolean eats(Player p){return meals.containsKey(p.getUniqueId());}

    // ---- Portions --------------------------------------------------------------------------------
    private String label(Block b,Food f){return f==Food.MARRONS && houses.contains(b)?"Plat chaud":f.label;}
    /** Null: this block is not to be eaten. Other foods than cakes only count in a stall, or in the list of the houses. */
    private String stock(Block b,Food f){
        if(shelter.test(b.getLocation()))return null;
        if(houses.contains(b))return "maison "+b.getX()+" "+b.getY()+" "+b.getZ();
        if(f==Food.GATEAU)return "gateau "+b.getX()+" "+b.getY()+" "+b.getZ();
        int stall=decor.stall(b);
        return stall<0?null:f.id+" "+stall;
    }
    private int left(String stock,Food f,Block b){
        int all=houses.contains(b)?(int)setting("maisons-parts",2,0,1000):portions(f);
        // A cake already started by the map has fewer slices.
        if(f==Food.GATEAU && (cakes.containsKey(b)?cakes.get(b):b.getBlockData()) instanceof Cake c)all=Math.min(all,c.getMaximumBites()+1-c.getBites());
        return Math.max(0,all-eaten.getOrDefault(stock,0));
    }
    private boolean closed(Block b){
        int stall=decor.stall(b);
        return stall>=0 && decor.wrecked(stall,setting("etal-perdu",.25,0,1));
    }
    /** New tier, or start of the event: everything is there again, except in the broken stalls. */
    void refill(){
        for(var id:List.copyOf(meals.keySet()))stop(id);
        cakes.forEach((b,whole)->{
            // Eaten to the end, or started: whole again. Gone with its support: it comes back with the village.
            if((b.getType()==Material.CAKE || b.getType().isAir() && emptied.contains(b)) && whole.isSupported(b))b.setBlockData(whole,false);
        });
        eaten.clear();emptied.clear();
        wholeCakes();
    }
    /** The cakes of the map are whole, whatever happened to them. Another block put there is left alone. */
    void wholeCakes(){
        var whole=Material.CAKE.createBlockData();
        for(var b:known){
            if(!b.getType().isAir() && b.getType()!=Material.CAKE || b.getBlockData().equals(whole) || !whole.isSupported(b))continue;
            b.setBlockData(whole,false);
        }
    }
    /** What the players eat, its signs, and the blocks that hold them: nobody breaks them by hand. */
    boolean guards(Block b){
        var food=Food.of(b.getType());
        if(food!=null && (food==Food.GATEAU?known.contains(b):stock(b,food)!=null))return true;
        var above=b.getRelative(0,1,0);
        if(known.contains(above) && above.getType()==Material.CAKE)return true;
        for(var l:labels){
            var data=l.sign.getBlockData();
            if(data instanceof org.bukkit.block.data.type.WallSign w){if(b.equals(l.sign) || b.equals(l.sign.getRelative(w.getFacing().getOppositeFace())))return true;}
            else if(data instanceof org.bukkit.block.data.type.Sign && (b.equals(l.sign) || b.equals(l.sign.getRelative(0,-1,0))))return true;
        }
        return false;
    }
    /** End of the event. The cakes are in the notebook of the village, which puts them back. */
    void clear(){
        for(var id:List.copyOf(meals.keySet()))stop(id);
        eaten.clear();emptied.clear();cakes.clear();told.clear();
    }

    // ---- Signs -------------------------------------------------------------------------------------
    /** A sign of the map, next to its food. The plugin writes on it; without the sign, nothing happens. */
    private static final class Label {
        final Food food;final Block sign;
        Block meal;
        Label(Food food,Block sign){this.food=food;this.sign=sign;}
    }
    /** How far from its sign a food may be. */
    private static final int NEAR=5;
    private List<Label> labels=List.of();
    /** One line per sign: "food x y z". */
    void reload(){
        var list=new ArrayList<Label>();
        for(var line:plugin.getConfig().getStringList("village.repas.panneaux")){
            var part=line.trim().split("\\s+");
            try{
                Food food=null;
                for(var f:Food.values())if(f.id.equals(part[0].toLowerCase(Locale.ROOT)))food=f;
                if(part[0].equalsIgnoreCase("plat"))food=Food.MARRONS;
                if(food==null || part.length!=4)throw new NumberFormatException();
                list.add(new Label(food,world.getBlockAt(Integer.parseInt(part[1]),Integer.parseInt(part[2]),Integer.parseInt(part[3]))));
            }catch(NumberFormatException e){plugin.getLogger().warning("Panneau d'aliment illisible : « "+line+" » (attendu : aliment x y z)");}
        }
        labels=list;
        houses=places("maisons");known=places("gateaux");
    }
    private Set<Block> places(String key){
        var list=new LinkedHashSet<Block>();
        for(var line:plugin.getConfig().getStringList("village.repas."+key)){
            var part=line.trim().split("\\s+");
            try{
                if(part.length!=3)throw new NumberFormatException();
                list.add(world.getBlockAt(Integer.parseInt(part[0]),Integer.parseInt(part[1]),Integer.parseInt(part[2])));
            }catch(NumberFormatException e){plugin.getLogger().warning("Aliment illisible dans « "+key+" » : « "+line+" » (attendu : x y z)");}
        }
        return list;
    }
    private Block nearest(Label l){
        Block best=null;
        double near=Double.MAX_VALUE;
        for(int x=-NEAR;x<=NEAR;x++)for(int y=-NEAR;y<=NEAR;y++)for(int z=-NEAR;z<=NEAR;z++){
            double far=x*x+y*y+z*z;
            if(far>=near)continue;
            var b=l.sign.getRelative(x,y,z);
            if(b.getType()==l.food.block && stock(b,l.food)!=null){best=b;near=far;}
        }
        return best;
    }
    /** Four short lines, well inside the borders of the sign. */
    static List<String> lines(String name,Food f,double hearts,double seconds,String last){
        // "Marrons chauds" would touch the borders.
        String brief=f==Food.MARRONS && name.equals(f.label)?"Marrons":f==Food.BOISSONS?"Boisson":name;
        return List.of(brief,"+"+number(hearts)+" ❤"+(f==Food.BOISSONS?" dégèle":" en "+number(seconds)+"s"),"rester appuyé",last);
    }
    private static String number(double v){return v==Math.rint(v)?""+(int)v:String.format(Locale.FRENCH,"%.1f",v);}
    /** Rewrites the signs whose text is no longer the right one, whatever changed it. */
    void write(boolean event){
        if(!plugin.getConfig().getBoolean("village.repas.actif",true))return;
        for(var l:labels){
            var at=l.sign;
            if(!world.isChunkLoaded(at.getX()>>4,at.getZ()>>4))continue;
            // The food is looked for by day, while everything is in place, or as soon as the event needs it.
            if(l.meal==null || !event && l.meal.getType()!=l.food.block)l.meal=nearest(l);
            if(!(at.getState(false) instanceof org.bukkit.block.Sign sign))continue;
            String name=l.meal==null?l.food.label:label(l.meal,l.food);
            var text=lines(name,l.food,hearts(l.food),ticks(l.food)/20.0,"dans l'event");
            boolean none=false;
            if(event && l.meal!=null){
                boolean broken=closed(l.meal) || l.meal.getType()!=l.food.block && !emptied.contains(l.meal);
                int left=broken?0:left(stock(l.meal,l.food),l.food,l.meal);
                none=left==0;
                text=broken?List.of(text.getFirst(),"Étal cassé","plus rien","à manger")
                    :none?List.of(text.getFirst(),"Plus rien","jusqu'au","prochain tier")
                    :lines(name,l.food,hearts(l.food),ticks(l.food)/20.0,"Reste "+left);
            }
            boolean changed=!sign.isWaxed();
            for(var side:org.bukkit.block.sign.Side.values()){
                var face=sign.getSide(side);
                for(int i=0;i<4;i++){
                    var line=(Component)Component.text(text.get(i),i==0?GOLD:none?RED:WHITE);
                    if(face.line(i).equals(line))continue;
                    face.line(i,line);changed=true;
                }
                // The outline of a glowing text follows the dye: with the black of a new sign it is nearly white.
                if(face.getColor()!=DyeColor.BROWN){face.setColor(DyeColor.BROWN);changed=true;}
                // Readable at night.
                if(!face.isGlowingText()){face.setGlowingText(true);changed=true;}
            }
            if(!changed)continue;
            sign.setWaxed(true);
            sign.update(false,false);
        }
    }

    // ---- The right button -------------------------------------------------------------------------
    /** True: the click was for the food. */
    boolean click(Player p,Block b,PlayerInteractEvent e){
        var food=Food.of(b.getType());
        if(food==null || !plugin.getConfig().getBoolean("village.repas.actif",true))return false;
        var stock=stock(b,food);
        if(stock==null)return false;
        var meal=meals.get(p.getUniqueId());
        if(meal==null || !meal.block.equals(b)){
            // Nothing to eat: the click keeps its usual use, a shield must still protect.
            String name=label(b,food);
            if(closed(b)){tell(p,name+" : cet étal est trop abîmé, plus rien à manger ici.");return false;}
            int left=left(stock,food,b);
            if(left==0){tell(p,name+" : il n'y en a plus avant le prochain tier.");return false;}
            if(full(p)){tell(p,name+" : ta vie est pleine. Reste "+left+(left>1?" parts.":" part."));return false;}
            stop(p.getUniqueId());
            meal=new Meal();
            meal.food=food;meal.block=b;meal.stock=stock;
            if(!serve(p,meal))return false;
            meals.put(p.getUniqueId(),meal);
            tell(p,name+" : +"+number(meal.hearts)+" ❤ en restant appuyé "+number(meal.ticks/20.0)+" s. Reste "+(left-1)+(left>2?" parts.":" part."));
        }
        meal.lastClick=Bukkit.getCurrentTick();
        e.setUseInteractedBlock(Event.Result.DENY);
        // A shield, a bow or a spear stays in use as long as the button is held: the game then stops repeating the
        // click, and this tells when it is released. tick() keeps it without effect. Anything else does nothing.
        e.setUseItemInHand(held(e.getItem())?Event.Result.ALLOW:Event.Result.DENY);
        return true;
    }
    private static boolean held(ItemStack item){
        if(item==null)return false;
        var m=item.getType();
        return m==Material.SHIELD || m==Material.BOW || m==Material.TRIDENT || m.name().endsWith("_SPEAR")
            || m==Material.CROSSBOW && item.getItemMeta() instanceof org.bukkit.inventory.meta.CrossbowMeta c && !c.hasChargedProjectiles();
    }
    private static boolean full(Player p){return p.getHealth()>=p.getAttribute(Attribute.MAX_HEALTH).getValue();}
    private void tell(Player p,String text){
        int now=Bukkit.getCurrentTick();
        if(now-told.getOrDefault(p.getUniqueId(),-1000)<60)return;
        told.put(p.getUniqueId(),now);
        p.sendMessage(Component.text(text,GOLD));
    }
    /** A portion is taken as a whole when it starts. False: the cake could not be written down, nobody touches it. */
    private boolean serve(Player p,Meal m){
        if(m.food==Food.GATEAU && !cakes.containsKey(m.block)){
            if(!(m.block.getBlockData() instanceof Cake whole) || !decor.remember(List.of(m.block)))return false;
            cakes.put(m.block,whole);
        }
        eaten.merge(m.stock,1,Integer::sum);
        m.tick=0;m.ticks=ticks(m.food);m.hearts=hearts(m.food);
        if(m.food==Food.BOISSONS)p.removePotionEffect(PotionEffectType.SLOWNESS);
        return true;
    }
    /** The slice disappears once its portion is over: the block must stay there while it is eaten. */
    private void slice(Meal m){
        if(m.food!=Food.GATEAU || m.block.getType()!=Material.CAKE || !(cakes.get(m.block) instanceof Cake whole))return;
        int bites=whole.getBites()+eaten.getOrDefault(m.stock,0);
        if(bites>whole.getMaximumBites() || left(m.stock,m.food,m.block)==0){emptied.add(m.block);m.block.setType(Material.AIR,false);return;}
        var data=(Cake)whole.clone();
        data.setBites(bites);
        m.block.setBlockData(data,false);
    }
    void stop(UUID id){
        var m=meals.remove(id);
        if(m==null)return;
        slice(m);
        if(Bukkit.getPlayer(id) instanceof Player p)slow(p,false);
    }
    private void slow(Player p,boolean on){
        var speed=p.getAttribute(Attribute.MOVEMENT_SPEED);
        boolean has=speed.getModifier(slow)!=null;
        if(on && !has)speed.addTransientModifier(new AttributeModifier(slow,setting("vitesse",.4,.05,1)-1,AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        if(!on && has)speed.removeModifier(slow);
    }
    private boolean aims(Player p,Block b){
        var eye=p.getEyeLocation();
        var range=p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        var hit=world.rayTraceBlocks(eye,eye.getDirection(),(range==null?4.5:range.getValue())+.5,FluidCollisionMode.NEVER,false);
        return hit!=null && b.equals(hit.getHitBlock());
    }
    void tick(){
        for(var id:List.copyOf(meals.keySet())){
            var m=meals.get(id);
            var p=Bukkit.getPlayer(id);
            if(p==null || p.isDead() || p.getWorld()!=world){stop(id);continue;}
            boolean raised=p.isHandRaised();
            // A raised hand that comes down is a released button; without one, the clicks have to keep coming.
            boolean pressed=raised || !m.wasRaised && Bukkit.getCurrentTick()-m.lastClick<=HOLD;
            m.wasRaised|=raised;
            if(!pressed || m.block.getType()!=m.food.block || !aims(p,m.block) || m.tick%5==0 && closed(m.block)){stop(id);continue;}
            // The shield never gets up, the bow never bends.
            if(raised)p.setActiveItemRemainingTime(p.getActiveItem().getMaxItemUseDuration(p));
            // A raised hand already walks slowly.
            slow(p,!raised);
            m.tick++;
            int bite=bite(m.hearts,m.ticks,m.tick);
            if(bite>0)p.heal(bite,EntityRegainHealthEvent.RegainReason.EATING);
            if(m.tick%4==1)crumbs(p,m);
            boolean full=full(p);
            if(m.tick<m.ticks && !full)continue;
            slice(m);
            int left=left(m.stock,m.food,m.block);
            if(full){tell(p,label(m.block,m.food)+" : ta vie est pleine. Reste "+left+(left>1?" parts.":" part."));stop(id);}
            else if(left==0){tell(p,label(m.block,m.food)+" : c'était la dernière part avant le prochain tier.");stop(id);}
            else if(!serve(p,m))stop(id);
        }
    }
    private void crumbs(Player p,Meal m){
        boolean drink=m.food==Food.BOISSONS;
        var at=p.getEyeLocation().add(p.getLocation().getDirection().multiply(.4)).subtract(0,.25,0);
        world.playSound(at,drink?Sound.ENTITY_GENERIC_DRINK:Sound.ENTITY_GENERIC_EAT,.6f,1f);
        if(drink)world.spawnParticle(Particle.SPLASH,at,4,.1,.05,.1,0);
        else world.spawnParticle(Particle.ITEM,at,6,.1,.05,.1,.04,new ItemStack(switch(m.food){
            case BOULANGERIE -> Material.BREAD;
            case MARRONS -> Material.BAKED_POTATO;
            case COURGES -> Material.MELON_SLICE;
            default -> Material.CAKE;
        }));
    }
}
