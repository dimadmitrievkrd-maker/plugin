package ru.prisoneconomy;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.server.ServerListPingEvent;
import net.kyori.adventure.text.event.ClickEvent;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class PrisonEconomy extends JavaPlugin implements Listener, CommandExecutor {
    private YamlConfiguration data;
    private File dataFile;
    private final Map<UUID, Location> lastLocations = new HashMap<>();
    private final Set<UUID> jailed = new HashSet<>();
    private final Map<UUID, UUID> pendingOffer = new HashMap<>();
    private final Map<UUID, Location> pos1 = new HashMap<>(), pos2 = new HashMap<>();
    private final Set<UUID> creditors = new HashSet<>();
    private final Map<UUID, UUID> pendingTpa = new HashMap<>();
    private final Map<UUID, Long> tpaExpiry = new HashMap<>();
    private final Map<UUID, Location> firstPos = new HashMap<>(), secondPos = new HashMap<>();
    private final Map<String, Location[]> regions = new HashMap<>();
    private final Map<String, String> regionTypes = new HashMap<>();
    private final Map<UUID, Integer> extraHomes = new HashMap<>();
    private final Map<UUID, TradeSession> activeTrades = new HashMap<>();
    private NamespacedKey treasuryKey;
    private NamespacedKey applicationBoxKey;
    private static final String KITSTART_TITLE = "KitStart — стартовый набор";
    private static final int KITSTART_SAVE_SLOT = 49;
    private NamespacedKey chickenBurgerKey;
    private NamespacedKey ordinaryChickenBurgerKey;
    private NamespacedKey lettuceSeedKey, lettuceKey, sauceKey, rawBunKey, toastedBunKey;
    private NamespacedKey cafeStockKey,cafeIncomeKey,cafeKitchenKey,cafeSellerKey;
    private NamespacedKey oilKey,slicesKey,friesKey,fryerKey;
    private final Set<String> lettuceCrops = new HashSet<>();
    private final Set<UUID> bhopEnabled = new HashSet<>();
    private final Map<UUID, Boolean> bhopWasGrounded = new HashMap<>();

    private void migrateLegacyDataFolder() {
        File legacyFolder = new File(getDataFolder().getParentFile(), "PrisonEconomy");
        if (!legacyFolder.isDirectory() || legacyFolder.equals(getDataFolder())) return;
        for (String fileName : List.of("registry.yml", "config.yml")) {
            File oldFile = new File(legacyFolder, fileName);
            File newFile = new File(getDataFolder(), fileName);
            if (!oldFile.isFile() || newFile.exists()) continue;
            try {
                Files.copy(oldFile.toPath(), newFile.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
                getLogger().info("Migrated " + fileName + " from the old PrisonEconomy folder.");
            } catch (IOException ex) {
                getLogger().severe("Could not migrate " + fileName + ": " + ex.getMessage());
            }
        }
    }

    @Override public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        migrateLegacyDataFolder();
        if (!new File(getDataFolder(), "config.yml").exists()) {
            getConfig().set("tax.rate", 0.0);
            saveConfig();
        } else {
            reloadConfig();
        }
        treasuryKey = new NamespacedKey("prisoneconomy", "treasury_barrel");
        applicationBoxKey = new NamespacedKey("prisoneconomy", "application_box_barrel");
        chickenBurgerKey = new NamespacedKey("prisoneconomy", "chicken_burger");
        ordinaryChickenBurgerKey = new NamespacedKey("prisoneconomy", "ordinary_chicken_burger");
        lettuceSeedKey = new NamespacedKey("prisoneconomy", "lettuce_seeds");
        lettuceKey = new NamespacedKey("prisoneconomy", "lettuce");
        sauceKey = new NamespacedKey("prisoneconomy", "burger_sauce");
        rawBunKey = new NamespacedKey("prisoneconomy", "raw_bun");
        toastedBunKey = new NamespacedKey("prisoneconomy", "toasted_bun");
        cafeStockKey=new NamespacedKey("prisoneconomy","cafe_stock"); cafeIncomeKey=new NamespacedKey("prisoneconomy","cafe_income"); cafeKitchenKey=new NamespacedKey("prisoneconomy","cafe_kitchen"); cafeSellerKey=new NamespacedKey("prisoneconomy","cafe_seller"); oilKey=new NamespacedKey("prisoneconomy","sunflower_oil"); slicesKey=new NamespacedKey("prisoneconomy","potato_slices"); friesKey=new NamespacedKey("prisoneconomy","cafe_fries"); fryerKey=new NamespacedKey("prisoneconomy","cafe_fryer");
        registerBurgerRecipes();
        dataFile = new File(getDataFolder(), "registry.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        lettuceCrops.addAll(data.getStringList("lettuce-crops"));
        for (String id : data.getStringList("creditors")) try { creditors.add(UUID.fromString(id)); } catch (Exception ignored) {}
        for (String id : data.getStringList("jailed")) try { jailed.add(UUID.fromString(id)); } catch (Exception ignored) {}
        for (Player p : Bukkit.getOnlinePlayers()) lastLocations.put(p.getUniqueId(), p.getLocation().clone());
        for (String cmd : List.of("приватдобавить","приватубрать","shopadd","житель","казна","ящикзаявлений","трейд","kreditor","credit","ipotec","принять","отклонить","погасить","гдедолжник","реестркнига","taxrate","tax","paytax","jail","unjail","палка","pos1","pos2","create","diamondlist","diamondtp","ipoooreg","pos","pvp","set","setspawnpoint","setspawn","spawn","setwarp","warp","delwarp","warps","post1","post2","deal","acceptdeal","declinedeal","tpa","tpaccept","tpdeny","sethome","home","plushome","plus","ип","ооо","принятьбизнес","отклонитьбизнес","забратьбизнес","франшиза","принятьфраншизу","отклонитьфраншизу","shopdel","kitstart","chickenburger","обычныйчикенбургер","bhop","кафе","продатькафе","принятькафе","отклонитькафе","забратькафе","кухня")) {
            PluginCommand c = getCommand(cmd);
            if (c != null) c.setExecutor(this);
        }
        loadRegions();
        new AdminBuildsAndBank(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        // Retry queued treasury deposits after chunk loads and on server startup.
        Bukkit.getScheduler().runTaskTimer(this, this::flushTreasuryPending, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::flushCafePending, 40L, 40L);
        getLogger().info("Diamond SMP enabled.");
    }

    @Override public void onDisable() { saveData(); }

    private void saveData() {
        data.set("creditors", creditors.stream().map(UUID::toString).toList());
        data.set("jailed", jailed.stream().map(UUID::toString).toList());
        data.set("lettuce-crops", new ArrayList<>(lettuceCrops));
        for (var e : lastLocations.entrySet()) data.set("last-locations."+e.getKey(), locString(e.getValue()));
        try { data.save(dataFile); } catch (IOException ex) { getLogger().severe("Could not save registry.yml: "+ex.getMessage()); }
    }
    private boolean admin(CommandSender s) { return s.isOp() || s.hasPermission("prisoneconomy.admin"); }
    private void msg(CommandSender s, String m) { s.sendMessage(ChatColor.GOLD+"[Diamond SMP] "+ChatColor.RESET+m); }
    private String locString(Location l) { return l.getWorld().getName()+", "+l.getBlockX()+", "+l.getBlockY()+", "+l.getBlockZ(); }
    private int diamonds(Player p) { int n=0; for (ItemStack i:p.getInventory().getStorageContents()) if(i!=null&&i.getType()==Material.DIAMOND)n+=i.getAmount(); return n; }
    private boolean takeDiamonds(Player p,int amount) {
        if(amount<=0||diamonds(p)<amount)return false;
        int left=amount;
        for(int slot=0;slot<p.getInventory().getStorageContents().length;slot++){
            ItemStack it=p.getInventory().getItem(slot);
            if(it==null||it.getType()!=Material.DIAMOND)continue;
            int take=Math.min(left,it.getAmount()); it.setAmount(it.getAmount()-take); left-=take;
            if(left==0)break;
        }
        p.updateInventory(); return left==0;
    }
    private void giveDiamonds(Player p,int amount) {
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(new ItemStack(Material.DIAMOND,amount));
        for(ItemStack item:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),item);
    }
    private String loanPath(String id) { return "loans."+id; }
    private String playerName(UUID id) { OfflinePlayer p=Bukkit.getOfflinePlayer(id); return p.getName()==null?id.toString():p.getName(); }
    private double owed(String id) {
        String path=loanPath(id);
        double principal=data.getDouble(path+".amount"), rate=data.getDouble(path+".percent"), paid=data.getDouble(path+".paid");
        long accepted=data.getLong(path+".accepted"), interval=Math.max(1L,data.getLong(path+".intervalMillis",86400000L));
        long periods=accepted<=0?0:Math.max(0,(System.currentTimeMillis()-accepted)/interval);
        return Math.max(0,Math.ceil(principal*Math.pow(1.0+rate/100.0,periods)-paid));
    }
    private long parseDuration(String value) {
        String v=value.toLowerCase(Locale.ROOT).trim();
        if(v.length()<2) throw new IllegalArgumentException();
        long n=Long.parseLong(v.substring(0,v.length()-1));
        if(n<1) throw new IllegalArgumentException();
        return switch(v.charAt(v.length()-1)) {
            case 'h' -> Math.multiplyExact(n,3600000L);
            case 'd' -> Math.multiplyExact(n,86400000L);
            default -> throw new IllegalArgumentException();
        };
    }
    private String formatInterval(long millis) {
        return millis%86400000L==0?(millis/86400000L)+"d":(millis/3600000L)+"h";
    }
    private String status(String id) {
        if(data.getBoolean(loanPath(id)+".closed"))return "ПОГАШЕН";
        if(data.getLong(loanPath(id)+".accepted")<=0)return "ОЖИДАЕТ ПРИНЯТИЯ";
        return System.currentTimeMillis()>data.getLong(loanPath(id)+".due")?"ПРОСРОЧЕН":"АКТИВЕН";
    }
    private void offer(Player lender, String[] a, String type) {
        if(a.length!=5){msg(lender,"Использование: /"+(type.equals("credit")?"credit":"ipotec")+" <игрок> <алмазы> <процент> <интервал> <срок> (пример: 2% 1h 7d)");return;}
        if(!admin(lender)&&!creditors.contains(lender.getUniqueId())){msg(lender,"У тебя нет прав кредитора.");return;}
        Player borrower=Bukkit.getPlayerExact(a[0]);
        if(borrower==null){msg(lender,"Игрок должен быть онлайн.");return;}
        try{
            int amount=Integer.parseInt(a[1]);
            String rateText=a[2].endsWith("%")?a[2].substring(0,a[2].length()-1):a[2];
            double rate=Double.parseDouble(rateText);
            long interval=parseDuration(a[3]), term=parseDuration(a[4]);
            if(amount<1||rate<0||rate>10000||term<86400000L||term>3650L*86400000L)throw new NumberFormatException();
            if(diamonds(lender)<amount){msg(lender,"Недостаточно алмазов в инвентаре.");return;}
            String id=UUID.randomUUID().toString(), path=loanPath(id);
            data.set(path+".lender",lender.getUniqueId().toString()); data.set(path+".borrower",borrower.getUniqueId().toString());
            data.set(path+".amount",amount); data.set(path+".percent",rate); data.set(path+".intervalMillis",interval);
            data.set(path+".intervalLabel",formatInterval(interval)); data.set(path+".paid",0); data.set(path+".due",0L);
            data.set(path+".termMillis",term); data.set(path+".termLabel",a[4]); data.set(path+".type",type);
            data.set(path+".closed",false); data.set(path+".accepted",0L);
            pendingOffer.put(borrower.getUniqueId(),UUID.fromString(id)); saveData();
            msg(lender,"Предложение отправлено. Алмазы спишутся только после принятия.");
            msg(borrower,"Предложен "+(type.equals("credit")?"кредит":"ипотека")+": "+amount+" алм., "+rate+"% каждые "+formatInterval(interval)+", срок "+a[4]+". /принять или /отклонить");
        }catch(Exception ex){msg(lender,"Неверные данные. Пример: /credit Steve 10 2% 1h 7d");}
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String cmd=c.getName().toLowerCase(Locale.ROOT);

        if(cmd.equals("bhop")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            UUID id=p.getUniqueId();
            if(bhopEnabled.remove(id)) {
                bhopWasGrounded.remove(id);
                msg(p,"Банихоп выключен.");
            } else {
                bhopEnabled.add(id);
                bhopWasGrounded.put(id,p.isOnGround());
                msg(p,"Банихоп включён. Разгоняйся и прыгай с разбега; удерживай пробел для серии прыжков.");
            }
            return true;
        }

        if(cmd.equals("kitstart")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            openKitStartEditor(p);
            return true;
        }

        if(cmd.equals("chickenburger") || cmd.equals("обычныйчикенбургер")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            boolean ordinary=cmd.equals("обычныйчикенбургер");
            int amount=1;
            int amountIndex=0;
            if(cmd.equals("chickenburger") && a.length>0 && a[0].equalsIgnoreCase("обычный")) {
                ordinary=true;
                amountIndex=1;
            }
            if(a.length>amountIndex+1 || (a.length>0 && amountIndex==0 && !ordinary && a.length>1))
                return usage(s,"/chickenburger [обычный] [количество 1-64] или /обычныйчикенбургер [количество 1-64]");
            if(a.length>amountIndex) {
                try { amount=Integer.parseInt(a[amountIndex]); }
                catch(NumberFormatException ex) { return usage(s,"/chickenburger [обычный] [количество 1-64] или /обычныйчикенбургер [количество 1-64]"); }
            }
            if(amount<1||amount>64) return usage(s,"/chickenburger [обычный] [количество 1-64] или /обычныйчикенбургер [количество 1-64]");
            ItemStack burger=ordinary?createOrdinaryChickenBurger(amount):createChickenBurger(amount);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(burger);
            for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
            msg(p,(ordinary?"Выдан обычный Чикенбургер x":"Выдан Чикенбургер с эффектами x")+amount+".");
            return true;
        }

        if(cmd.equals("житель")) {
            if(!(s instanceof Player p)){msg(s,"Команда только в игре.");return true;}
            if(a.length>0&&a[0].equalsIgnoreCase("продавец")) {
                if(a.length==2&&a[1].equalsIgnoreCase("цены")){openCafePrices(p);return true;}
                if(a.length==2&&a[1].equalsIgnoreCase("фритюрница")){giveFryer(p);return true;}
                if(a.length==2&&(a[1].equalsIgnoreCase("бочка")||a[1].equalsIgnoreCase("доход"))) { giveReplacementCafeIncomeBarrel(p); return true; }
                if(a.length==1){spawnCafeSeller(p);return true;}
                return usage(s,"/житель продавец [цены|бочка]");
            }
            if(!admin(s))return deny(s);
            if(a.length==0){openVillagerSetup(p);return true;}
            if(a.length==1&&(a[0].equalsIgnoreCase("талончик")||a[0].equalsIgnoreCase("заявление"))){
                String kind=a[0].equalsIgnoreCase("талончик")?"ticket":"application";
                org.bukkit.entity.Villager v=(org.bukkit.entity.Villager)p.getWorld().spawnEntity(p.getLocation(),org.bukkit.entity.EntityType.VILLAGER);
                v.setAI(false);v.setAware(false);v.setCollidable(false);v.setInvulnerable(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setCanPickupItems(false);
                v.addScoreboardTag("prisoneconomy_"+kind+"_villager");v.setCustomNameVisible(true);v.setCustomName(kind.equals("ticket")?ChatColor.GOLD+"Выдача талончиков":ChatColor.GREEN+"Подача заявлений");
                msg(p,kind.equals("ticket")?"Житель талончиков создан.":"Житель заявлений создан.");return true;
            }
            return usage(s,"/житель [талончик|заявление|продавец [цены]]");
        }
        if(cmd.equals("ящикзаявлений")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            if(data.contains("applicationBox.location.world")) { msg(p,"Ящик заявлений уже установлен."); return true; }
            ItemStack item=new ItemStack(Material.BARREL);
            var meta=item.getItemMeta();
            meta.displayName(Component.text("Почтовый ящик заявлений"));
            meta.lore(List.of(Component.text("Принимает только книги и книги с пером"),Component.text("Сверху автоматически устанавливается воронка")));
            meta.getPersistentDataContainer().set(applicationBoxKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);
            item.setItemMeta(meta);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(item);
            for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
            msg(p,"Специальная бочка выдана. Поставь её там, где игроки будут сдавать заявления.");
            return true;
        }
        if(cmd.equals("казна")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            org.bukkit.block.Barrel existing=findTreasuryBarrel();
            if(existing!=null) { msg(p,"Казна уже установлена: "+existing.getX()+", "+existing.getY()+", "+existing.getZ()+"."); return true; }
            data.set("treasury.location",null);
            data.set("treasury.itemIssued",false);
            ItemStack item=new ItemStack(Material.BARREL);
            var meta=item.getItemMeta();
            meta.displayName(Component.text("Казна PrisonEconomy"));
            meta.lore(List.of(Component.text("Единая казна алмазов с жителей"),Component.text("Устанавливается как обычная бочка")));
            meta.getPersistentDataContainer().set(treasuryKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);
            item.setItemMeta(meta);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(item);
            for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
            data.set("treasury.itemIssued",true); saveData();
            msg(p,"Бочка казны выдана. Поставь её в нужном месте: алмазы с покупок у созданных жителей будут поступать туда.");
            return true;
        }
        if(cmd.equals("трейд") || cmd.equals("trade")) { if(!(s instanceof Player p))return usage(s,"/трейд <ник>"); if(a.length!=1)return usage(s,"/трейд <ник>"); Player target=Bukkit.getPlayerExact(a[0]); if(target==null){msg(p,"Игрок должен быть онлайн.");return true;} if(target.equals(p)){msg(p,"Нельзя обмениваться с самим собой.");return true;} startTrade(p,target); return true; }
        if(cmd.equals("diamondtp")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            if(a.length!=4) return usage(s,"/diamondtp <мир> <x> <y> <z>");
            World world=Bukkit.getWorld(a[0]);
            if(world==null) { msg(p,"Мир не найден: "+a[0]); return true; }
            try {
                double x=Double.parseDouble(a[1]), y=Double.parseDouble(a[2]), z=Double.parseDouble(a[3]);
                p.teleport(new Location(world,x+0.5,y,z+0.5,p.getLocation().getYaw(),p.getLocation().getPitch()));
                msg(p,"Телепортация к месту хранения алмазов выполнена.");
            } catch(NumberFormatException ex) { msg(p,"Координаты должны быть числами."); }
            return true;
        }

        if(cmd.equals("приватдобавить") || cmd.equals("приватубрать")) {
            if(!s.isOp()) return deny(s);
            if(a.length!=2) return usage(s,"/приватдобавить или /приватубрать <регион> <ник>");
            String region=a[0].toLowerCase(Locale.ROOT);
            String path="regions."+region;
            if(!data.contains(path)) { msg(s,"Приват '"+region+"' не найден."); return true; }
            if(!a[1].matches("[A-Za-z0-9_]{3,16}")) { msg(s,"Неверный ник игрока."); return true; }
            UUID target=Bukkit.getOfflinePlayer(a[1]).getUniqueId();
            List<String> access=new ArrayList<>(data.getStringList(path+".containerAccess"));
            if(cmd.equals("приватдобавить")) {
                if(!access.contains(target.toString())) access.add(target.toString());
                data.set(path+".containerAccess",access); saveData();
                msg(s,a[1]+" добавлен в список доступа к сундукам и бочкам привата "+region+". Строить он не сможет.");
            } else {
                access.remove(target.toString());
                data.set(path+".containerAccess",access); saveData();
                msg(s,a[1]+" удалён из списка доступа к контейнерам привата "+region+".");
            }
            return true;
        }

        if(cmd.equals("pos1") || cmd.equals("pos2") || cmd.equals("pos")) {
            if(!s.isOp()) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Эту команду можно выполнить только в игре."); return true; }
            String point;
            if(cmd.equals("pos1")) point="1";
            else if(cmd.equals("pos2")) point="2";
            else {
                if(a.length!=1 || !(a[0].equals("1") || a[0].equals("2")))
                    return usage(s,"/pos1, /pos2 или /pos <1|2>");
                point=a[0];
            }
            Location selected=p.getLocation().getBlock().getLocation();
            if(selected.getWorld()==null) { msg(p,"ОШИБКА: не удалось определить мир."); return true; }
            (point.equals("1")?pos1:pos2).put(p.getUniqueId(),selected);
            msg(p,"УСПЕХ: точка "+point+" сохранена: "+selected.getWorld().getName()+" "+selected.getBlockX()+", "+selected.getBlockY()+", "+selected.getBlockZ()+".");
            return true;
        }
        if(cmd.equals("create") && a.length>=1 && a[0].equalsIgnoreCase("shop")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) return true;
            if(a.length!=2) return usage(s,"/create shop <id>");
            String id=a[1].toLowerCase(Locale.ROOT);
            if(!id.matches("[a-z0-9_-]{1,32}") || data.contains("shops."+id)){msg(p,"Неверный или занятый ID магазина.");return true;}
            Location one=pos1.get(p.getUniqueId()), two=pos2.get(p.getUniqueId());
            if(one==null||two==null||one.getWorld()!=two.getWorld()){msg(p,"Сначала выдели магазин: /pos1 и /pos2.");return true;}
            Location[] box={new Location(one.getWorld(),Math.min(one.getBlockX(),two.getBlockX()),Math.min(one.getBlockY(),two.getBlockY()),Math.min(one.getBlockZ(),two.getBlockZ())),new Location(one.getWorld(),Math.max(one.getBlockX(),two.getBlockX()),Math.max(one.getBlockY(),two.getBlockY()),Math.max(one.getBlockZ(),two.getBlockZ()))};
            String parent=null;
            for(String rn:regions.keySet()) if(inside(box[0],regions.get(rn))&&inside(box[1],regions.get(rn))){parent=rn;break;}
            if(parent==null){msg(p,"Магазин должен полностью находиться внутри существующего RG.");return true;}
            ConfigurationSection shops=data.getConfigurationSection("shops");
            if(shops!=null) for(String old:shops.getKeys(false)){Location[] b=shopRegion(old);if(b!=null&&boxesOverlap(box,b)){msg(p,"Территория пересекается с магазином "+old+".");return true;}}
            String path="shops."+id;
            data.set(path+".world",one.getWorld().getName());
            data.set(path+".x1",box[0].getBlockX());data.set(path+".x2",box[1].getBlockX());
            data.set(path+".y1",box[0].getBlockY());data.set(path+".y2",box[1].getBlockY());
            data.set(path+".z1",box[0].getBlockZ());data.set(path+".z2",box[1].getBlockZ());
            data.set(path+".parent",parent);data.set(path+".createdBy",p.getUniqueId().toString());data.set(path+".access",new ArrayList<String>());
            saveData();msg(p,"Магазин "+id+" создан внутри RG "+parent+". Выдать доступ: /shopadd "+id+" <ник>.");
            return true;
        }
        if(cmd.equals("shopadd")) {
            if(!admin(s)) return deny(s);
            if(a.length<3||a.length>5)return usage(s,"/shopadd <магазин> <ник> <время: 1h|7d> [цена_в_алмазах] [комиссия%]");
            String path="shops."+a[0];
            if(!data.contains(path)){msg(s,"Магазин не найден.");return true;}
            OfflinePlayer target=Bukkit.getOfflinePlayer(a[1]);
            if(target.getName()==null){msg(s,"Игрок не найден.");return true;}
            long duration;
            try { duration=parseDuration(a[2]); if(duration<3600000L || duration>3650L*86400000L) throw new IllegalArgumentException(); }
            catch(Exception ex) { msg(s,"Неверное время. Примеры: 1h, 12h, 7d, 30d. Минимум 1 час, максимум 10 лет."); return true; }
            int price=0, commission=0;
            try {
                if(a.length>=4)price=Integer.parseInt(a[3]);
                if(price<0||price>1000000)throw new NumberFormatException();
                if(a.length==5) {
                    String raw=a[4].endsWith("%")?a[4].substring(0,a[4].length()-1):a[4];
                    commission=Integer.parseInt(raw);
                }
                if(commission<0||commission>100)throw new NumberFormatException();
            } catch(Exception ex){msg(s,"Цена должна быть от 0 до 1000000 алмазов, комиссия — от 0 до 100%.");return true;}
            Player renter=target.getPlayer();
            if(price>0 && renter==null){msg(s,"Чтобы списать оплату, игрок должен быть онлайн.");return true;}
            if(price>0 && diamonds(renter)<price){msg(s,"У игрока недостаточно алмазов для аренды.");return true;}
            if(price>0 && !takeDiamonds(renter,price)){msg(s,"Не удалось списать алмазы.");return true;}
            UUID uuid=target.getUniqueId();
            List<String> access=new ArrayList<>(data.getStringList(path+".access"));
            access.clear();
            access.add(uuid.toString());
            long expires=System.currentTimeMillis()+duration;
            data.set(path+".owner",uuid.toString());
            data.set(path+".access",access);
            data.set(path+".accessExpiry."+uuid,expires);
            data.set(path+".rentPrice",price);
            data.set(path+".commissionPercent",commission);
            saveData();
            if(price>0)depositTreasuryDiamonds(price);
            msg(s,"Магазин "+a[0]+" выдан игроку "+target.getName()+" на "+a[2]+". Оплата: "+price+" алм. Комиссия с входящих алмазов: "+commission+"%.");
            if(renter!=null)msg(renter,"Ты арендовал магазин "+a[0]+" на "+a[2]+". Оплачено: "+price+" алм. Доступ закончится автоматически.");
            return true;
        }
        if(cmd.equals("create")) {
            if(!(s instanceof Player p)) { msg(s,"Команду нужно выполнить в игре."); return true; }
            if(a.length<1 || a.length>4) return usage(s,"/create <id> [region|city] [владелец] [название] ИЛИ /create rg <id>");
            String type, name, ownerArg=null, displayName;
            if(a[0].equalsIgnoreCase("rg") || a[0].equalsIgnoreCase("region") || a[0].equalsIgnoreCase("city") || a[0].equalsIgnoreCase("house")) {
                if(a.length<2) return usage(s,"/create rg <название> или /create city <id> <владелец> [название]");
                type=a[0].equalsIgnoreCase("rg")?"region":a[0].toLowerCase(Locale.ROOT);
                name=a[1].toLowerCase(Locale.ROOT);
                if(type.equals("city")) {
                    if(a.length<3) { msg(s,"Для города укажи владельца: /create city <id> <ник> [название]."); return true; }
                    ownerArg=a[2];
                    displayName=a.length>=4?a[3]:name;
                } else displayName=a.length>=3?a[2]:name;
            } else {
                name=a[0].toLowerCase(Locale.ROOT);
                type=a.length>=2?(a[1].equalsIgnoreCase("rg")?"region":a[1].toLowerCase(Locale.ROOT)):"region";
                if(type.equals("city")) {
                    if(a.length<3) { msg(s,"Для города укажи владельца: /create <id> city <ник> [название]."); return true; }
                    ownerArg=a[2];
                    displayName=a.length>=4?a[3]:name;
                } else displayName=a.length>=3?a[2]:name;
            }
            if(!name.matches("[a-z0-9_-]{1,32}")) { msg(s,"Имя региона: латиница, цифры, _ или -."); return true; }
            if(!Set.of("house","city","region").contains(type)) { msg(s,"Тип: rg (region), city или house."); return true; }
            if(data.contains("regions."+name)) { msg(s,"Регион с таким именем уже существует."); return true; }
            if(type.equals("city") && !ownerArg.matches("[A-Za-z0-9_]{3,16}")) { msg(s,"Неверный ник владельца."); return true; }
            Location one=pos1.get(p.getUniqueId()), two=pos2.get(p.getUniqueId());
            if(one==null || two==null || one.getWorld()!=two.getWorld()) { msg(s,"Сначала выдели обе точки: /pos1 и /pos2. Проверь подтверждения координат."); return true; }
            String parentCity=null;
            if(type.equals("house") && !p.isOp()) {
                ConfigurationSection cities=data.getConfigurationSection("regions");
                if(cities!=null) for(String cityName:cities.getKeys(false)) {
                    String cityPath="regions."+cityName;
                    if(!data.getString(cityPath+".type","").equals("city")) continue;
                    Location[] cityCorners=dataRegion(cityName);
                    if(cityCorners!=null && inside(one,cityCorners) && inside(two,cityCorners)
                        && p.getUniqueId().toString().equals(data.getString(cityPath+".owner",""))) {
                        parentCity=cityName; break;
                    }
                }
                if(parentCity==null) { msg(p,"Создавать дома может только OP или владелец города, и только внутри своего города."); return true; }
            } else if(!p.isOp()) {
                msg(p,"Создавать города и обычные приваты могут только администраторы с OP."); return true;
            }
            if(type.equals("house") && parentCity==null) {
                ConfigurationSection cities=data.getConfigurationSection("regions");
                if(cities!=null) for(String cityName:cities.getKeys(false)) {
                    String cityPath="regions."+cityName;
                    if(!data.getString(cityPath+".type","").equals("city")) continue;
                    Location[] cityCorners=dataRegion(cityName);
                    if(cityCorners!=null && inside(one,cityCorners) && inside(two,cityCorners)) { parentCity=cityName; break; }
                }
                if(parentCity==null) { msg(p,"Дом должен находиться внутри территории города."); return true; }
            }
            String owner=type.equals("city")?Bukkit.getOfflinePlayer(ownerArg).getUniqueId().toString():p.getUniqueId().toString();
            String base="regions."+name;
            data.set(base+".world",one.getWorld().getName());
            data.set(base+".x1",Math.min(one.getBlockX(),two.getBlockX())); data.set(base+".x2",Math.max(one.getBlockX(),two.getBlockX()));
            data.set(base+".y1",Math.min(one.getBlockY(),two.getBlockY())); data.set(base+".y2",Math.max(one.getBlockY(),two.getBlockY()));
            data.set(base+".z1",Math.min(one.getBlockZ(),two.getBlockZ())); data.set(base+".z2",Math.max(one.getBlockZ(),two.getBlockZ()));
            data.set(base+".type",type); data.set(base+".owner",owner); data.set(base+".createdBy",p.getUniqueId().toString()); data.set(base+".displayName",displayName); data.set(base+".pvp",false);
            if(type.equals("house") && parentCity!=null) data.set(base+".city",parentCity);
            loadRegions(); saveData();
            msg(s,"Регион "+name+" создан. Название: "+displayName+". "+(type.equals("city")?"Владелец: "+ownerArg+". ":"")+"PvP выключено.");
            return true;
        }

        if(cmd.equals("pvp")) {
            if(!admin(s)) return deny(s);
            if(a.length!=2 || !(a[1].equalsIgnoreCase("true")||a[1].equalsIgnoreCase("false")||a[1].equalsIgnoreCase("enable")||a[1].equalsIgnoreCase("disable")))
                return usage(s,"/pvp <название> <true|false>");
            String key="regions."+a[0].toLowerCase(Locale.ROOT);
            if(!data.contains(key)){msg(s,"Регион '"+a[0]+"' не найден.");return true;}
            boolean enabled=a[1].equalsIgnoreCase("true")||a[1].equalsIgnoreCase("enable");
            data.set(key+".pvp",enabled); saveData(); loadRegions();
            msg(s,"PvP в регионе "+a[0]+": "+(enabled?"включено":"выключено")+".");
            return true;
        }
        if(cmd.equals("set") && a.length==2 && a[0].equalsIgnoreCase("spawn") && a[1].equalsIgnoreCase("point")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) return true;
            saveLocation("spawn",p.getLocation()); msg(p,"Точка спавна установлена."); return true;
        }
        if(cmd.equals("setspawnpoint") || cmd.equals("setspawn")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду нужно выполнить в игре."); return true; }
            saveLocation("spawn",p.getLocation());
            msg(p,"Точка спавна установлена.");
            return true;
        }
        if(cmd.equals("setwarp")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду нужно выполнить в игре."); return true; }
            if(a.length!=1) return usage(s,"/setwarp <имя>");
            String name=a[0].toLowerCase(Locale.ROOT);
            if(!name.matches("[a-z0-9_-]{1,24}")) { msg(s,"Имя варпа: латиница, цифры, _ или - (до 24 символов)."); return true; }
            saveLocation("warps."+name,p.getLocation());
            msg(p,"Варп '"+name+"' сохранён.");
            return true;
        }
        if(cmd.equals("warp")) {
            if(!(s instanceof Player p)) { msg(s,"Команду нужно выполнить в игре."); return true; }
            if(a.length!=1) return usage(s,"/warp <имя>");
            String name=a[0].toLowerCase(Locale.ROOT);
            Location destination=readLocation("warps."+name);
            if(destination==null) { msg(p,"Варп '"+name+"' не найден."); return true; }
            p.teleport(destination);
            msg(p,"Телепортация на варп '"+name+"'.");
            return true;
        }
        if(cmd.equals("delwarp")) {
            if(!admin(s)) return deny(s);
            if(a.length!=1) return usage(s,"/delwarp <имя>");
            String name=a[0].toLowerCase(Locale.ROOT);
            if(!data.contains("warps."+name+".world")) { msg(s,"Такого варпа нет."); return true; }
            data.set("warps."+name,null);
            saveData();
            msg(s,"Варп '"+name+"' удалён.");
            return true;
        }
        if(cmd.equals("warps")) {
            ConfigurationSection section=data.getConfigurationSection("warps");
            Set<String> names=section==null?Set.of():section.getKeys(false);
            msg(s,names.isEmpty()?"Варпов пока нет.":"Доступные варпы: "+String.join(", ",new TreeSet<>(names)));
            return true;
        }
        if(cmd.equals("post1") || cmd.equals("post2")) {
            if(!(s instanceof Player p)) return true;
            Location at=p.getLocation().getBlock().getLocation();
            String city=findOwnedCity(p,at);
            if(city==null){msg(p,"Эту точку можно выбрать только внутри собственного города.");return true;}
            Map<UUID,Location> selected=cmd.equals("post1")?firstPos:secondPos;
            selected.put(p.getUniqueId(),at);
            msg(p,(cmd.equals("post1")?"Первая":"Вторая")+" точка участка установлена в городе "+city+".");
            return true;
        }
        if(cmd.equals("deal")) {
            if(!(s instanceof Player seller)) return true;
            if(a.length!=2) return usage(s,"/deal <игрок> <цена_в_алмазах>");
            Player buyer=Bukkit.getPlayerExact(a[0]);
            if(buyer==null){msg(s,"Покупатель должен быть онлайн.");return true;}
            if(buyer.equals(seller)){msg(s,"Нельзя продать участок самому себе.");return true;}
            int price;
            try{price=Integer.parseInt(a[1]);if(price<1||price>1000000)throw new NumberFormatException();}
            catch(Exception ex){msg(s,"Цена должна быть от 1 до 1000000 алмазов.");return true;}
            Location one=firstPos.get(seller.getUniqueId()),two=secondPos.get(seller.getUniqueId());
            if(one==null||two==null||one.getWorld()!=two.getWorld()){msg(s,"Сначала выбери обе точки участка командами /post1 и /post2.");return true;}
            String city=findOwnedCity(seller,one);
            if(city==null||!city.equals(findOwnedCity(seller,two))){msg(s,"Обе точки должны находиться внутри одного твоего города.");return true;}
            if(overlapsExistingPlot(one,two,null)){msg(s,"Участок пересекается с уже зарегистрированным домом или сделкой.");return true;}
            String id=UUID.randomUUID().toString().substring(0,8);
            String path="deals."+id;
            data.set(path+".seller",seller.getUniqueId().toString());data.set(path+".buyer",buyer.getUniqueId().toString());
            data.set(path+".city",city);data.set(path+".price",price);data.set(path+".created",System.currentTimeMillis());
            data.set(path+".world",one.getWorld().getName());
            data.set(path+".x1",Math.min(one.getBlockX(),two.getBlockX()));data.set(path+".x2",Math.max(one.getBlockX(),two.getBlockX()));
            data.set(path+".y1",Math.min(one.getBlockY(),two.getBlockY()));data.set(path+".y2",Math.max(one.getBlockY(),two.getBlockY()));
            data.set(path+".z1",Math.min(one.getBlockZ(),two.getBlockZ()));data.set(path+".z2",Math.max(one.getBlockZ(),two.getBlockZ()));
            data.set(path+".status","pending");saveData();
            msg(seller,"Предложение #"+id+" отправлено игроку "+buyer.getName()+" за "+price+" алм.");msg(buyer,"Тебе предложен участок в городе "+city+" за "+price+" алм. Принять: /acceptdeal "+id+"; отказать: /declinedeal "+id);
            return true;
        }
        if(cmd.equals("acceptdeal") || cmd.equals("declinedeal")) {
            if(!(s instanceof Player buyer)) return true;
            if(a.length!=1)return usage(s,"/"+cmd+" <ID>");
            String id=a[0].toLowerCase(Locale.ROOT),path="deals."+id;
            if(!data.contains(path+".status")||!data.getString(path+".status").equals("pending")){msg(s,"Активная сделка не найдена.");return true;}
            if(!buyer.getUniqueId().toString().equals(data.getString(path+".buyer"))){msg(s,"Это предложение адресовано другому игроку.");return true;}
            UUID sellerId=UUID.fromString(data.getString(path+".seller"));Player seller=Bukkit.getPlayer(sellerId);
            if(cmd.equals("declinedeal")){data.set(path+".status","declined");saveData();msg(buyer,"Сделка отклонена.");if(seller!=null)msg(seller,buyer.getName()+" отклонил сделку #"+id+".");return true;}
            if(seller==null){msg(buyer,"Продавец должен быть в сети для завершения сделки.");return true;}
            String city=data.getString(path+".city");
            if(!data.getString("regions."+city+".type","").equals("city")||!sellerId.toString().equals(data.getString("regions."+city+".owner"))){msg(buyer,"Город или право продавца больше не действуют. Сделка отменена.");data.set(path+".status","cancelled");saveData();return true;}
            Location one=dealCorner(path,true),two=dealCorner(path,false);
            if(one==null||two==null||!inside(one,dataRegion(city))||!inside(two,dataRegion(city))||overlapsExistingPlot(one,two,id)){msg(buyer,"Участок больше нельзя продать: границы изменились или есть пересечение.");data.set(path+".status","cancelled");saveData();return true;}
            int price=data.getInt(path+".price");
            if(diamonds(buyer)<price){msg(buyer,"Недостаточно алмазов.");return true;}
            if(!takeDiamonds(buyer,price)){msg(buyer,"Не удалось списать алмазы.");return true;}
            giveDiamonds(seller,price);
            String plot="plot_"+id,base="regions."+plot;
            data.set(base+".world",one.getWorld().getName());data.set(base+".x1",Math.min(one.getBlockX(),two.getBlockX()));data.set(base+".x2",Math.max(one.getBlockX(),two.getBlockX()));
            data.set(base+".y1",Math.min(one.getBlockY(),two.getBlockY()));data.set(base+".y2",Math.max(one.getBlockY(),two.getBlockY()));
            data.set(base+".z1",Math.min(one.getBlockZ(),two.getBlockZ()));data.set(base+".z2",Math.max(one.getBlockZ(),two.getBlockZ()));
            data.set(base+".type","house");data.set(base+".owner",buyer.getUniqueId().toString());data.set(base+".city",city);data.set(base+".pvp",data.getBoolean("regions."+city+".pvp",false));
            data.set(path+".status","accepted");data.set(path+".plot",plot);data.set(path+".completed",System.currentTimeMillis());
            loadRegions();saveData();msg(buyer,"Участок куплен. Теперь у тебя права на строительство внутри него.");msg(seller,"Сделка #"+id+" завершена. Получено "+price+" алм.");return true;
        }
        if(cmd.equals("spawn")) {
            if(!(s instanceof Player p)) return true;
            Location spawn=readLocation("spawn"); if(spawn==null){msg(p,"Спавн ещё не настроен.");return true;}
            p.teleport(spawn); msg(p,"Телепортация на спавн."); return true;
        }
        if(cmd.equals("tpa")) {
            if(!(s instanceof Player p)) return true;
            if(a.length!=1) return usage(s,"/tpa <ник>");
            Player target=Bukkit.getPlayerExact(a[0]);
            if(target==null){msg(p,"Игрок не найден или не в сети.");return true;}
            if(target.equals(p)){msg(p,"Нельзя отправить запрос самому себе.");return true;}
            pendingTpa.put(target.getUniqueId(),p.getUniqueId()); tpaExpiry.put(target.getUniqueId(),System.currentTimeMillis()+60000L);
            msg(p,"Запрос на телепортацию отправлен игроку "+target.getName()+".");
            net.kyori.adventure.text.Component line=net.kyori.adventure.text.Component.text(p.getName()+" хочет телепортироваться к вам. ");
            target.sendMessage(line.append(net.kyori.adventure.text.Component.text("[ПРИНЯТЬ]").color(net.kyori.adventure.text.format.NamedTextColor.GREEN).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tpaccept "+p.getName())).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.Component.text("Принять запрос"))))
                .append(net.kyori.adventure.text.Component.text(" "))
                .append(net.kyori.adventure.text.Component.text("[ОТКЛОНИТЬ]").color(net.kyori.adventure.text.format.NamedTextColor.RED).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tpdeny "+p.getName())).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.Component.text("Отклонить запрос")))));
            return true;
        }
        if(cmd.equals("tpaccept") || cmd.equals("tpdeny")) {
            if(!(s instanceof Player target)) return true;
            UUID from=pendingTpa.get(target.getUniqueId());
            if(from==null || System.currentTimeMillis()>tpaExpiry.getOrDefault(target.getUniqueId(),0L)){pendingTpa.remove(target.getUniqueId());tpaExpiry.remove(target.getUniqueId());msg(target,"Запросов на телепортацию нет или он истёк.");return true;}
            Player requester=Bukkit.getPlayer(from);
            pendingTpa.remove(target.getUniqueId());tpaExpiry.remove(target.getUniqueId());
            if(cmd.equals("tpdeny")){msg(target,"Запрос отклонён.");if(requester!=null)msg(requester,target.getName()+" отклонил запрос.");return true;}
            if(requester==null){msg(target,"Игрок уже вышел.");return true;}
            requester.teleport(target.getLocation()); msg(requester,"Телепортация выполнена.");msg(target,"Запрос принят.");return true;
        }
        if(cmd.equals("sethome")) {
            if(!(s instanceof Player p)) return true;
            String name=a.length==0?"home":a[0].toLowerCase(Locale.ROOT);
            if(!name.matches("[a-z0-9_-]{1,24}")){msg(p,"Имя дома: латиница, цифры, _ или -.");return true;}
            String base="homes."+p.getUniqueId()+"."+name;
            int count=data.getConfigurationSection("homes."+p.getUniqueId())==null?0:data.getConfigurationSection("homes."+p.getUniqueId()).getKeys(false).size();
            int max=admin(p)?Integer.MAX_VALUE:2+data.getInt("home-bonus."+p.getUniqueId(),0);
            if(!data.contains(base)&&count>=max){msg(p,"Лимит домов: "+max+".");return true;}
            saveLocation(base,p.getLocation()); msg(p,"Дом '"+name+"' сохранён.");return true;
        }
        if(cmd.equals("home")) {
            if(!(s instanceof Player p)) return true;
            String name=a.length==0?"home":a[0].toLowerCase(Locale.ROOT);
            Location home=readLocation("homes."+p.getUniqueId()+"."+name);
            if(home==null){msg(p,"Дом не найден.");return true;}
            p.teleport(home);msg(p,"Телепортация домой.");return true;
        }
        if(cmd.equals("plushome") || cmd.equals("plus")) {
            if(!admin(s)) return deny(s);
            String player; String amountText;
            if(cmd.equals("plus")) {
                if(a.length!=4||!a[0].equalsIgnoreCase("set")||!a[1].equalsIgnoreCase("home")) return usage(s,"/plus set home <игрок> <количество>");
                player=a[2]; amountText=a[3];
            } else {
                if(a.length!=2) return usage(s,"/plushome <игрок> <количество>");
                player=a[0]; amountText=a[1];
            }
            if(amountText.isEmpty()){msg(s,"Укажи количество: /plushome <игрок> <количество> или /plus set home <игрок> <количество>.");return true;}
            OfflinePlayer target=Bukkit.getOfflinePlayer(player);
            if(target.getName()==null){msg(s,"Игрок не найден.");return true;}
            try{int n=Integer.parseInt(amountText);if(n<1||n>1000)throw new NumberFormatException();String k="home-bonus."+target.getUniqueId();data.set(k,data.getInt(k)+n);saveData();msg(s,"Игроку "+target.getName()+" добавлено домов: "+n+".");}
            catch(Exception ex){msg(s,"Количество должно быть от 1 до 1000.");}
            return true;
        }
        if(cmd.equals("taxrate")){
            if(!admin(s))return deny(s);
            if(a.length!=1)return usage(s,"/taxrate <процент>");
            try{double v=Double.parseDouble(a[0]);if(v<0||v>100)throw new NumberFormatException();getConfig().set("tax.rate",v);saveConfig();msg(s,"Ставка налога установлена: "+v+"%.");}catch(Exception e){msg(s,"Неверная ставка.");}return true;
        }
        if(cmd.equals("tax")){msg(s,"Ставка налога: "+getConfig().getDouble("tax.rate",0)+"%. Механизм и период начисления настраиваются в config.yml.");return true;}
        if(cmd.equals("paytax")){msg(s,"Оплата налога пока не активирована: требуется определить, за что и с какой периодичностью начисляется налог.");return true;}
        if(cmd.equals("kreditor")){
            if(!admin(s))return deny(s);
            if(a.length!=1)return usage(s,"/kreditor <игрок>");
            OfflinePlayer target=Bukkit.getOfflinePlayer(a[0]);
            if(target.getName()==null){msg(s,"Игрок не найден.");return true;}
            if(creditors.remove(target.getUniqueId()))msg(s,"Права кредитора сняты: "+target.getName());
            else {creditors.add(target.getUniqueId());msg(s,"Права кредитора выданы: "+target.getName());}
            saveData();return true;
        }
        if(cmd.equals("credit")||cmd.equals("ipotec")){
            if(!(s instanceof Player p)){msg(s,"Только игрок.");return true;}
            if(a.length==5 && a[0].startsWith("талон:")){
                UUID owner=resolveTicketOwner(a[0]);if(owner==null){msg(p,"Талон не найден или срок его действия истёк.");return true;}
                Player target=Bukkit.getPlayer(owner);if(target==null){msg(p,"Владелец талона должен быть онлайн.");return true;}
                String[] args=a.clone();args[0]=target.getName();offer(p,args,cmd);consumeTicket(a[0]);return true;
            }
            offer(p,a,cmd);return true;
        }
        if(cmd.equals("принять")){
            if(!(s instanceof Player p))return true;
            UUID id=pendingOffer.get(p.getUniqueId()); if(id==null){msg(p,"Нет ожидающих предложений.");return true;}
            String path=loanPath(id.toString()); Player lender=Bukkit.getPlayer(UUID.fromString(data.getString(path+".lender")));
            if(lender==null){msg(p,"Кредитор должен быть онлайн.");return true;}
            int amount=data.getInt(path+".amount");
            if(!takeDiamonds(lender,amount)){msg(p,"У кредитора недостаточно алмазов. Сделка отменена.");data.set(path,null);pendingOffer.remove(p.getUniqueId());saveData();return true;}
            long now=System.currentTimeMillis();
            giveDiamonds(p,amount); data.set(path+".accepted",now); data.set(path+".due",now+data.getLong(path+".termMillis"));
            data.set(path+".borrower-location",locString(p.getLocation())); pendingOffer.remove(p.getUniqueId()); saveData();
            msg(p,"Получено "+amount+" алмазов. Ставка "+data.getDouble(path+".percent")+"% каждые "+data.getString(path+".intervalLabel")+". Срок до "+new Date(data.getLong(path+".due"))+".");msg(lender,"Игрок принял договор.");return true;
        }
        if(cmd.equals("отклонить")){if(s instanceof Player p){UUID id=pendingOffer.remove(p.getUniqueId());if(id!=null){data.set(loanPath(id.toString()),null);saveData();msg(p,"Предложение отклонено.");}}return true;}
        if(cmd.equals("погасить")){
            if(!(s instanceof Player p))return true;if(a.length!=1)return usage(s,"/погасить <алмазы>");
            try{int amount=Integer.parseInt(a[0]);String id=null;for(String k:data.getConfigurationSection("loans")==null?Set.<String>of():data.getConfigurationSection("loans").getKeys(false)){if(data.getString(loanPath(k)+".borrower","").equals(p.getUniqueId().toString())&&!data.getBoolean(loanPath(k)+".closed")){id=k;break;}}
                if(id==null){msg(p,"Активный долг не найден.");return true;}double rest=owed(id);if(amount<1||amount>rest){msg(p,"Сумма должна быть от 1 до "+(long)rest+".");return true;}if(!takeDiamonds(p,amount)){msg(p,"Недостаточно алмазов.");return true;}
                UUID lenderId=UUID.fromString(data.getString(loanPath(id)+".lender"));Player lender=Bukkit.getPlayer(lenderId);if(lender!=null)giveDiamonds(lender,amount);
                data.set(loanPath(id)+".paid",data.getDouble(loanPath(id)+".paid")+amount);if(owed(id)==0)data.set(loanPath(id)+".closed",true);saveData();msg(p,"Платёж принят. Остаток: "+(long)owed(id)+" алм.");return true;
            }catch(Exception e){msg(p,"Неверная сумма.");return true;}
        }
        if(cmd.equals("гдедолжник")){
            if(!admin(s))return deny(s);
            ConfigurationSection sec=data.getConfigurationSection("loans");if(sec==null){msg(s,"Договоров пока нет.");return true;}
            msg(s,"Список просроченных должников:");
            for(String id:sec.getKeys(false)){String path=loanPath(id);if(!status(id).equals("ПРОСРОЧЕН"))continue;UUID borrower=UUID.fromString(data.getString(path+".borrower"));Player online=Bukkit.getPlayer(borrower);Location l=online!=null?online.getLocation():lastLocations.get(borrower);String coords=l==null?data.getString(path+".borrower-location","координаты неизвестны"):locString(l);msg(s,playerName(borrower)+" — долг "+(long)owed(id)+" алм.; "+coords);}
            return true;
        }
        if(cmd.equals("реестркнига")){if(!admin(s))return deny(s);if(!(s instanceof Player p))return true;giveRegistryBook(p);return true;}
        if(cmd.equals("jail")){if(!admin(s))return deny(s);if(a.length!=1)return usage(s,"/jail <игрок>");Player t=Bukkit.getPlayerExact(a[0]);if(t==null){msg(s,"Игрок не найден.");return true;}jailed.add(t.getUniqueId());t.setGameMode(GameMode.ADVENTURE);t.sendMessage("Вы заключены в тюрьму.");saveData();msg(s,"Игрок заключён.");return true;}
        if(cmd.equals("unjail")){if(!admin(s))return deny(s);if(a.length!=1)return usage(s,"/unjail <игрок>");OfflinePlayer target=Bukkit.getOfflinePlayer(a[0]);if(target.getName()==null){msg(s,"Игрок не найден. Он должен хотя бы раз заходить на сервер.");return true;}UUID id=target.getUniqueId();if(!jailed.remove(id)){msg(s,"Игрок "+target.getName()+" не находится в тюрьме.");return true;}Player online=target.getPlayer();if(online!=null){online.setGameMode(GameMode.SURVIVAL);online.sendMessage("Вы освобождены из тюрьмы.");}saveData();msg(s,"Игрок "+target.getName()+" освобождён из тюрьмы.");return true;}
        if(cmd.equals("палка")) {
            if(!admin(s)) return deny(s);
            if(!(s instanceof Player p)) { msg(s,"Команду можно выполнить только в игре."); return true; }
            ItemStack stick=new ItemStack(Material.STICK);
            var meta=stick.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD+"Проверка реестра земель");
            meta.setLore(List.of("Проверяет земельные участки и магазины"));
            stick.setItemMeta(meta);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(stick);
            for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
            msg(p,"Палка реестра выдана.");
            return true;
        }

        if(cmd.equals("shopdel")) {
            if(!admin(s)) return deny(s);
            if(a.length!=1) return usage(s,"/shopdel <магазин>");
            String id=a[0].toLowerCase(Locale.ROOT);
            String path="shops."+id;
            if(!data.contains(path)) { msg(s,"Магазин "+id+" не найден."); return true; }
            data.set(path,null);
            saveData();
            msg(s,"Магазин "+id+" удалён из реестра. Блоки на месте не изменены.");
            return true;
        }


        if(cmd.equals("ип") || cmd.equals("ооо")) {
            if(!admin(s)) return deny(s);
            if(a.length<2 || a.length>3) return usage(s,"/"+cmd+" <ник> <название> [цена_в_алмазах]");
            boolean byTicket=a[0].startsWith("талон:");
            UUID ticketOwner=byTicket?resolveTicketOwner(a[0]):null;
            if(byTicket && ticketOwner==null){msg(s,"Талон не найден или срок его действия истёк.");return true;}
            OfflinePlayer target=byTicket?Bukkit.getOfflinePlayer(ticketOwner):Bukkit.getOfflinePlayer(a[0]);
            if(target.getName()==null) { msg(s,"Игрок не найден. Он должен хотя бы раз заходить на сервер."); return true; }
            if(data.contains("businesses."+target.getUniqueId()+".type")){msg(s,"У игрока уже зарегистрирован бизнес. Сначала администратор должен забрать его.");return true;}
            String businessName=a[1].replace('_',' ');
            int price=0;
            try { if(a.length==3) price=Integer.parseInt(a[2]); if(price<0||price>1000000) throw new NumberFormatException(); }
            catch(Exception ex){msg(s,"Цена должна быть от 0 до 1000000 алмазов.");return true;}
            String path="businessOffers."+UUID.randomUUID().toString().substring(0,8);
            data.set(path+".type",cmd.equals("ип")?"ИП":"ООО"); data.set(path+".target",target.getUniqueId().toString());
            data.set(path+".name",businessName); data.set(path+".price",price); data.set(path+".offeredBy",s.getName());
            data.set(path+".status","pending"); data.set(path+".created",System.currentTimeMillis()); if(byTicket)consumeTicket(a[0]); else saveData();
            String id=path.substring("businessOffers.".length());
            msg(s,"Предложение #"+id+" отправлено "+target.getName()+".");
            if(target.isOnline()) {
                Player recipient=target.getPlayer();
                recipient.sendMessage(Component.text("Тебе предложили регистрацию "+data.getString(path+".type")+" «"+businessName+"» за "+price+" алм. "));
                recipient.sendMessage(Component.text("[Принять предложение]").color(net.kyori.adventure.text.format.NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/принятьбизнес "+id)).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("Нажми, чтобы принять регистрацию"))).append(Component.text(" ")).append(Component.text("[Отклонить]").color(net.kyori.adventure.text.format.NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/отклонитьбизнес "+id)).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("Нажми, чтобы отклонить предложение")))));
            }
            else msg(s,"Игрок должен зайти, чтобы увидеть предложение и принять его.");
            return true;
        }
        if(cmd.equals("принятьбизнес") || cmd.equals("отклонитьбизнес")) {
            if(!(s instanceof Player p) || a.length!=1) return usage(s,"/"+cmd+" <ID>");
            String path="businessOffers."+a[0];
            if(!data.getString(path+".status","").equals("pending") || !p.getUniqueId().toString().equals(data.getString(path+".target"))) {msg(s,"Предложение не найдено или адресовано не тебе.");return true;}
            if(cmd.equals("отклонитьбизнес")){data.set(path+".status","declined");saveData();msg(p,"Предложение отклонено.");return true;}
            int price=data.getInt(path+".price");
            if(price>0 && diamonds(p)<price){msg(p,"Недостаточно алмазов.");return true;}
            if(price>0 && !takeDiamonds(p,price)){msg(p,"Не удалось списать алмазы. Проверь обычные алмазы в основном инвентаре.");return true;}
            String key="businesses."+p.getUniqueId();
            data.set(key+".type",data.getString(path+".type")); data.set(key+".player",p.getName());
            data.set(key+".name",data.getString(path+".name")); data.set(key+".registeredBy",data.getString(path+".offeredBy"));
            data.set(key+".price",price); data.set(key+".registeredAt",System.currentTimeMillis());
            data.set(path+".status","accepted"); data.set(path+".acceptedAt",System.currentTimeMillis()); saveData();
            if(price>0)depositTreasuryDiamonds(price);
            msg(p,"Зарегистрировано: "+data.getString(key+".type")+" «"+data.getString(key+".name")+"». Оплачено в казну: "+price+" алм.");
            return true;
        }
        if(cmd.equals("забратьбизнес")) {
            if(!admin(s)) return deny(s);
            if(a.length!=1)return usage(s,"/забратьбизнес <ник>");
            OfflinePlayer target=Bukkit.getOfflinePlayer(a[0]);
            String key="businesses."+target.getUniqueId();
            if(!data.contains(key+".type")){msg(s,"У игрока нет зарегистрированного бизнеса.");return true;}
            data.set(key,null); saveData(); msg(s,"Бизнес игрока "+a[0]+" аннулирован администратором."); return true;
        }
        if(cmd.equals("франшиза")) {
            if(!(s instanceof Player owner) || a.length!=2)return usage(s,"/франшиза <ник> <цена>");
            String ownerKey="businesses."+owner.getUniqueId();
            if(!data.getString(ownerKey+".type","").equals("ООО")){msg(owner,"Выдавать франшизу может только владелец ООО.");return true;}
            Player target=Bukkit.getPlayerExact(a[0]);
            if(target==null || target.equals(owner)){msg(owner,"Укажи другого игрока, который сейчас онлайн.");return true;}
            int price; try{price=Integer.parseInt(a[1]);if(price<1||price>1000000)throw new NumberFormatException();}catch(Exception ex){msg(owner,"Цена должна быть от 1 до 1000000 алмазов.");return true;}
            String id=UUID.randomUUID().toString().substring(0,8), path="franchiseOffers."+id;
            data.set(path+".company",owner.getUniqueId().toString()); data.set(path+".target",target.getUniqueId().toString());
            data.set(path+".companyName",data.getString(ownerKey+".name","ООО")); data.set(path+".price",price);
            data.set(path+".status","pending"); data.set(path+".created",System.currentTimeMillis()); saveData();
            msg(owner,"Предложение франшизы #"+id+" отправлено "+target.getName()+".");
            msg(target,"Тебе предложена франшиза ООО «"+data.getString(ownerKey+".name","ООО")+"» за "+price+" алм. /принятьфраншизу "+id+" или /отклонитьфраншизу "+id);
            return true;
        }
        if(cmd.equals("принятьфраншизу") || cmd.equals("отклонитьфраншизу")) {
            if(!(s instanceof Player p) || a.length!=1)return usage(s,"/"+cmd+" <ID>");
            String path="franchiseOffers."+a[0];
            if(!data.getString(path+".status","").equals("pending") || !p.getUniqueId().toString().equals(data.getString(path+".target"))){msg(s,"Предложение не найдено или адресовано другому игроку.");return true;}
            if(cmd.equals("отклонитьфраншизу")){data.set(path+".status","declined");saveData();msg(p,"Франшиза отклонена.");return true;}
            if(cmd.equals("принятьфраншизу") && !data.getString("businesses."+p.getUniqueId()+".type","").equals("ИП")){msg(p,"Купить франшизу можно только при наличии зарегистрированного ИП.");return true;}
            int price=data.getInt(path+".price");
            if(diamonds(p)<price){msg(p,"Недостаточно алмазов.");return true;}
            if(!takeDiamonds(p,price)){msg(p,"Не удалось списать алмазы.");return true;}
            UUID company=UUID.fromString(data.getString(path+".company"));
            Player companyOwner=Bukkit.getPlayer(company);
            if(companyOwner==null || !data.getString("businesses."+company+".type","").equals("ООО")){giveDiamonds(p,price);msg(p,"ООО больше не зарегистрировано или владелец вышел. Алмазы возвращены.");return true;}
            String fr="businesses."+company+".franchises."+p.getUniqueId();
            data.set(fr+".player",p.getName());data.set(fr+".price",price);data.set(fr+".grantedAt",System.currentTimeMillis());
            data.set(path+".status","accepted");data.set(path+".acceptedAt",System.currentTimeMillis());saveData();
            giveDiamonds(companyOwner,price);
            msg(p,"Франшиза ООО «"+data.getString(path+".companyName")+"» оформлена. Ты не становишься владельцем ООО.");
            msg(companyOwner,p.getName()+" купил франшизу за "+price+" алм."); return true;
        }
        if(cmd.equals("кафе")) {
            if(!admin(s))return deny(s);
            if(!(s instanceof Player p))return true;
            if(a.length==2&&a[0].equalsIgnoreCase("создать")) {
                String id=a[1].toLowerCase(Locale.ROOT);if(!id.matches("[a-z0-9_-]{1,24}")||data.contains("cafes."+id)){msg(p,"Некорректный или занятый ID.");return true;}
                Location x=pos1.get(p.getUniqueId()),y=pos2.get(p.getUniqueId());if(x==null||y==null||x.getWorld()!=y.getWorld()){msg(p,"Сначала выдели территорию через /pos1 и /pos2.");return true;}
                String q="cafes."+id;data.set(q+".world",x.getWorld().getName());data.set(q+".x1",Math.min(x.getBlockX(),y.getBlockX()));data.set(q+".x2",Math.max(x.getBlockX(),y.getBlockX()));data.set(q+".y1",Math.min(x.getBlockY(),y.getBlockY()));data.set(q+".y2",Math.max(x.getBlockY(),y.getBlockY()));data.set(q+".z1",Math.min(x.getBlockZ(),y.getBlockZ()));data.set(q+".z2",Math.max(x.getBlockZ(),y.getBlockZ()));data.set(q+".owner","");data.set(q+".sellers",new ArrayList<String>());data.set(q+".price",5);saveData();msg(p,"Кафе создано. Выдать: /кафе выдать "+id+" <ник> <цена|бесплатно> <комиссия%>.");return true;
            }
            if(a.length==5&&a[0].equalsIgnoreCase("выдать")) {
                String q="cafes."+a[1];if(!data.contains(q+".world")){msg(p,"Кафе не найдено.");return true;}
                OfflinePlayer t=Bukkit.getOfflinePlayer(a[2]);if(t.getName()==null||!isCafeBusiness(t.getUniqueId())){msg(p,"Получатель должен иметь ИП или ООО.");return true;}
                if(!data.getString(q+".owner","").isBlank()){msg(p,"Кафе уже выдано.");return true;}
                int price,fee;try{price=a[3].equalsIgnoreCase("бесплатно")?0:Integer.parseInt(a[3]);fee=Integer.parseInt(a[4].replace("%",""));if(price<0||price>1000000||fee<0||fee>100)throw new Exception();}catch(Exception ex){msg(p,"Укажи цену или «бесплатно» и комиссию 0–100%.");return true;}
                Player buyer=t.getPlayer();if(price>0&&(buyer==null||diamonds(buyer)<price)){msg(p,"Игрок должен быть онлайн и иметь нужные алмазы.");return true;}if(price>0&&!takeDiamonds(buyer,price)){msg(p,"Не удалось списать алмазы.");return true;}
                data.set(q+".owner",t.getUniqueId().toString());data.set(q+".commission",fee);data.set(q+".pricePaid",price);saveData();if(price>0)depositTreasuryDiamonds(price);msg(p,"Кафе выдано "+t.getName()+". Комиссия: "+fee+"%.");if(buyer!=null)msg(buyer,"Тебе выдано кафе "+a[1]+". Встань внутри него и напиши /житель продавец.");return true;
            }
            return usage(s,"/кафе создать <id> | /кафе выдать <id> <ник> <цена|бесплатно> <комиссия%>");
        }
        if(cmd.equals("забратькафе")){if(!admin(s))return deny(s);if(a.length!=1)return usage(s,"/забратькафе <id>");String q="cafes."+a[0];if(!data.contains(q+".world")){msg(s,"Кафе не найдено.");return true;}for(String u:data.getStringList(q+".sellers"))try{org.bukkit.entity.Entity e=Bukkit.getEntity(UUID.fromString(u));if(e!=null)e.remove();}catch(Exception ignored){}data.set(q+".owner","");data.set(q+".sellers",new ArrayList<String>());data.set(q+".stock",null);data.set(q+".income",null);data.set(q+".kitchen",null);data.set(q+".pending",null);saveData();msg(s,"Кафе изъято. Содержимое физических бочек осталось в них.");return true;}
        if(cmd.equals("продатькафе")){if(!(s instanceof Player p)||a.length!=3)return usage(s,"/продатькафе <id> <ник> <цена>");String q="cafes."+a[0];if(!p.getUniqueId().toString().equals(data.getString(q+".owner",""))){msg(p,"Это не твоё кафе.");return true;}Player buyer=Bukkit.getPlayerExact(a[1]);if(buyer==null||buyer.equals(p)||!isBusiness(buyer)){msg(p,"Покупатель должен быть онлайн и иметь ИП или ООО.");return true;}int price;try{price=Integer.parseInt(a[2]);if(price<1||price>1000000)throw new Exception();}catch(Exception ex){msg(p,"Неверная цена.");return true;}String id=UUID.randomUUID().toString().substring(0,8),o="cafeOffers."+id;data.set(o+".cafe",a[0]);data.set(o+".seller",p.getUniqueId().toString());data.set(o+".buyer",buyer.getUniqueId().toString());data.set(o+".price",price);data.set(o+".status","pending");saveData();msg(p,"Предложение #"+id+" отправлено.");msg(buyer,"Тебе предлагают кафе "+a[0]+" за "+price+" алм. /принятькафе "+id+" или /отклонитькафе "+id);return true;}
        if(cmd.equals("принятькафе")||cmd.equals("отклонитькафе")){if(!(s instanceof Player p)||a.length!=1)return usage(s,"/"+cmd+" <ID>");String o="cafeOffers."+a[0],id=data.getString(o+".cafe",""),q="cafes."+id;if(!data.getString(o+".status","").equals("pending")||!p.getUniqueId().toString().equals(data.getString(o+".buyer",""))){msg(p,"Предложение не найдено.");return true;}if(cmd.equals("отклонитькафе")){data.set(o+".status","declined");saveData();msg(p,"Отказано.");return true;}if(!isBusiness(p)||!data.getString(o+".seller","").equals(data.getString(q+".owner",""))){msg(p,"Нужен действующий ИП/ООО, владелец не должен измениться.");return true;}int price=data.getInt(o+".price");if(diamonds(p)<price||!takeDiamonds(p,price)){msg(p,"Недостаточно алмазов.");return true;}UUID old=UUID.fromString(data.getString(o+".seller"));data.set(q+".owner",p.getUniqueId().toString());data.set(o+".status","accepted");saveData();Player seller=Bukkit.getPlayer(old);if(seller!=null)giveDiamonds(seller,price);else {data.set(q+".sellerPaymentPending",data.getInt(q+".sellerPaymentPending",0)+price);data.set(q+".lastSeller",old.toString());}saveData();msg(p,"Кафе куплено. Продавцы и бочки сохранены.");if(seller!=null)msg(seller,"Кафе продано за "+price+" алм.");return true;}
        if(cmd.equals("кухня")){if(!admin(s))return deny(s);if(!(s instanceof Player p))return true;ItemStack it=new ItemStack(Material.CRAFTING_TABLE);var m=it.getItemMeta();m.displayName(Component.text("Кухонный стол кафе"));m.getPersistentDataContainer().set(cafeKitchenKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);it.setItemMeta(m);giveCafeItem(p,it);msg(p,"Стол выдан. Поставь внутри кафе.");return true;}
        if(cmd.equals("ipoooreg")){if(!admin(s))return deny(s);return usage(s,"/ип <ник> <название> [цена] или /ооо <ник> <название> [цена]");}
        if(cmd.equals("diamondlist")){if(!admin(s))return deny(s);scanLoadedContainers(s);return true;}
        return true;
    }




    private boolean isCafeBusiness(UUID id){String t=data.getString("businesses."+id+".type","");return t.equals("ИП")||t.equals("ООО");}
    private String cafeAt(Location l){ConfigurationSection c=data.getConfigurationSection("cafes");if(c==null)return null;for(String id:c.getKeys(false)){String q="cafes."+id;World w=Bukkit.getWorld(data.getString(q+".world",""));if(w==null||w!=l.getWorld()||data.getString(q+".owner","").isBlank())continue;Location[] b={new Location(w,data.getInt(q+".x1"),data.getInt(q+".y1"),data.getInt(q+".z1")),new Location(w,data.getInt(q+".x2"),data.getInt(q+".y2"),data.getInt(q+".z2"))};if(inside(l,b))return id;}return null;}
    private boolean cafeOwner(String id,Player p){return p.getUniqueId().toString().equals(data.getString("cafes."+id+".owner",""));}
    private void giveCafeItem(Player p,ItemStack i){Map<Integer,ItemStack> o=p.getInventory().addItem(i);for(ItemStack x:o.values())p.getWorld().dropItemNaturally(p.getLocation(),x);}
    private void giveReplacementCafeIncomeBarrel(Player p) {
        String uuid=p.getUniqueId().toString();
        ConfigurationSection cafes=data.getConfigurationSection("cafes");
        if(cafes==null){msg(p,"Кафе не найдено.");return;}
        for(String id:cafes.getKeys(false)) {
            String q="cafes."+id;
            if(!uuid.equals(data.getString(q+".owner",""))) continue;
            if(!isCafeBusiness(p.getUniqueId())) {msg(p,"Для получения бочки нужно действующее ИП или ООО.");return;}
            int preserved=data.getInt(q+".replacementDiamonds",0);
            if(data.contains(q+".income.world")) {
                World w=Bukkit.getWorld(data.getString(q+".income.world"));
                if(w!=null) {
                    Block b=w.getBlockAt(data.getInt(q+".income.x"),data.getInt(q+".income.y"),data.getInt(q+".income.z"));
                    if(b.getType()==Material.BARREL && b.getState() instanceof org.bukkit.block.Barrel oldBarrel) {
                        for(ItemStack item:oldBarrel.getInventory().getContents()) {
                            if(item!=null && item.getType()==Material.DIAMOND) preserved+=item.getAmount();
                        }
                        b.setType(Material.AIR);
                    }
                }
            }
            data.set(q+".income",null);
            data.set(q+".replacementDiamonds",preserved);
            saveData();
            giveCafeItem(p,cafeBarrel(id,true));
            msg(p,"Старая бочка удалена, новая выдана. Алмазы будут перенесены в неё после установки.");
            return;
        }
        msg(p,"У тебя нет кафе в собственности.");
    }

    private ItemStack cafeBarrel(String id,boolean income){ItemStack i=new ItemStack(Material.BARREL);var m=i.getItemMeta();m.displayName(Component.text(income?"Бочка заработка кафе":"Склад еды кафе"));m.getPersistentDataContainer().set(income?cafeIncomeKey:cafeStockKey,org.bukkit.persistence.PersistentDataType.STRING,id);i.setItemMeta(m);return i;}
    private static class CafeMenuHolder implements InventoryHolder{final String id;final String kind;CafeMenuHolder(String i,String k){id=i;kind=k;}public Inventory getInventory(){return null;}}
    private void spawnCafeSeller(Player p){String id=cafeAt(p.getLocation());if(id==null||!cafeOwner(id,p)){msg(p,"Продавцов можно создавать только внутри своего кафе.");return;}List<String> ids=new ArrayList<>(data.getStringList("cafes."+id+".sellers"));ids.removeIf(u->{try{return Bukkit.getEntity(UUID.fromString(u))==null;}catch(Exception e){return true;}});if(ids.size()>=2){msg(p,"В кафе максимум два продавца.");return;}org.bukkit.entity.Villager v=(org.bukkit.entity.Villager)p.getWorld().spawnEntity(p.getLocation(),org.bukkit.entity.EntityType.VILLAGER);v.setAI(false);v.setAware(false);v.setInvulnerable(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setCustomNameVisible(true);v.setCustomName(ChatColor.GOLD+"Кафе — продавец");v.getPersistentDataContainer().set(cafeSellerKey,org.bukkit.persistence.PersistentDataType.STRING,id);ids.add(v.getUniqueId().toString());data.set("cafes."+id+".sellers",ids);if(ids.size()==1){giveCafeItem(p,cafeBarrel(id,false));giveCafeItem(p,cafeBarrel(id,true));}saveData();msg(p,"Продавец создан ("+ids.size()+"/2).");}
    private void openCafePrices(Player p){String id=cafeAt(p.getLocation());if(id==null||!cafeOwner(id,p)){msg(p,"Ты должен находиться в своём кафе.");return;}Inventory inv=Bukkit.createInventory(new CafeMenuHolder(id,"price"),27,Component.text("Цены кафе"));inv.setItem(11,priceItem(Material.COOKED_CHICKEN,"Чикенбургер",data.getInt("cafes."+id+".price",5)));inv.setItem(15,priceItem(Material.BAKED_POTATO,"Картошка фри",data.getInt("cafes."+id+".friesPrice",5)));p.openInventory(inv);}
    private ItemStack priceItem(Material mat,String name,int n){ItemStack i=new ItemStack(mat);var m=i.getItemMeta();m.displayName(Component.text(name+": "+n+" алм."));m.lore(List.of(Component.text("ЛКМ +1, ПКМ -1, Shift ±10")));i.setItemMeta(m);return i;}
    private Inventory cafeInventory(String id,String kind){String q="cafes."+id+"."+kind;if(!data.contains(q+".world"))return null;World w=Bukkit.getWorld(data.getString(q+".world",""));if(w==null)return null;Block b=w.getBlockAt(data.getInt(q+".x"),data.getInt(q+".y"),data.getInt(q+".z"));return b.getState() instanceof org.bukkit.block.Barrel br?br.getInventory():null;}
    private boolean ordinaryBurger(ItemStack i){return i!=null&&i.hasItemMeta()&&i.getItemMeta().getPersistentDataContainer().has(ordinaryChickenBurgerKey,org.bukkit.persistence.PersistentDataType.BYTE);}
    private void flushCafePending(){ConfigurationSection c=data.getConfigurationSection("cafes");if(c==null)return;for(String id:c.getKeys(false)){Inventory inv=cafeInventory(id,"income");if(inv==null)continue;List<ItemStack> remain=new ArrayList<>();for(Object o:data.getList("cafes."+id+".pending",List.of()))if(o instanceof ItemStack it){Map<Integer,ItemStack> over=inv.addItem(it.clone());remain.addAll(over.values());}data.set("cafes."+id+".pending",remain);}saveData();}
    private void cafeSale(Player p,String id,int product){Inventory stock=cafeInventory(id,"stock"),income=cafeInventory(id,"income");if(stock==null||income==null){msg(p,"Не установлены обе специальные бочки.");return;}int slot=-1;for(int n=0;n<stock.getSize();n++)if(product==0?ordinaryBurger(stock.getItem(n)):isFries(stock.getItem(n))){slot=n;break;}if(slot<0){msg(p,"Товар закончился.");return;}int price=Math.max(1,data.getInt("cafes."+id+(product==0?".price":".friesPrice"),5));if(diamonds(p)<price){msg(p,"Нужно "+price+" алм.");return;}if(!takeDiamonds(p,price))return;ItemStack b=stock.getItem(slot);if(b.getAmount()==1)stock.setItem(slot,null);else b.setAmount(b.getAmount()-1);giveCafeItem(p,product==0?createOrdinaryChickenBurger(1):fries(1));int fee=price*Math.max(0,Math.min(100,data.getInt("cafes."+id+".commission",0)))/100;List<ItemStack> pend=new ArrayList<>();for(Object o:data.getList("cafes."+id+".pending",List.of()))if(o instanceof ItemStack it)pend.add(it.clone());int net=price-fee;while(net>0){int k=Math.min(64,net);pend.add(new ItemStack(Material.DIAMOND,k));net-=k;}data.set("cafes."+id+".pending",pend);saveData();if(fee>0)depositTreasuryDiamonds(fee);flushCafePending();msg(p,"Покупка совершена за "+price+" алм.");}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeSellerClick(PlayerInteractEntityEvent e){if(!(e.getRightClicked() instanceof org.bukkit.entity.Villager v))return;String id=v.getPersistentDataContainer().get(cafeSellerKey,org.bukkit.persistence.PersistentDataType.STRING);if(id==null)return;e.setCancelled(true);if(!id.equals(cafeAt(e.getPlayer().getLocation()))){msg(e.getPlayer(),"Продавец работает только в кафе.");return;}Inventory inv=Bukkit.createInventory(new CafeMenuHolder(id,"sell"),27,Component.text("Кафе — меню"));ItemStack b=createOrdinaryChickenBurger(1);var m=b.getItemMeta();m.lore(List.of(Component.text("Цена: "+data.getInt("cafes."+id+".price",5)+" алм.")));b.setItemMeta(m);inv.setItem(11,b);ItemStack f=fries(1);var fm=f.getItemMeta();fm.lore(List.of(Component.text("Цена: "+data.getInt("cafes."+id+".friesPrice",5)+" алм.")));f.setItemMeta(fm);inv.setItem(15,f);e.getPlayer().openInventory(inv);}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeMenuClick(InventoryClickEvent e){if(!(e.getView().getTopInventory().getHolder() instanceof CafeMenuHolder h))return;e.setCancelled(true);if(!(e.getWhoClicked() instanceof Player p))return;if(h.kind.equals("price")){int raw=e.getRawSlot();if((raw==11||raw==15)&&cafeOwner(h.id,p)){String path="cafes."+h.id+(raw==11?".price":".friesPrice");int d=e.isShiftClick()?10:1;if(e.isRightClick())d=-d;int n=Math.max(1,Math.min(4096,data.getInt(path,5)+d));data.set(path,n);saveData();e.getInventory().setItem(raw,priceItem(raw==11?Material.COOKED_CHICKEN:Material.BAKED_POTATO,raw==11?"Чикенбургер":"Картошка фри",n));}}else if(e.getRawSlot()==11)cafeSale(p,h.id,0);else if(e.getRawSlot()==15)cafeSale(p,h.id,1);}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeMenuDrag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof CafeMenuHolder)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeBarrelPlace(org.bukkit.event.block.BlockPlaceEvent e){ItemStack it=e.getItemInHand();if(it==null||!it.hasItemMeta())return;var p=it.getItemMeta().getPersistentDataContainer();String id=p.get(cafeStockKey,org.bukkit.persistence.PersistentDataType.STRING);boolean income=false;if(id==null){id=p.get(cafeIncomeKey,org.bukkit.persistence.PersistentDataType.STRING);income=true;}if(id==null)return;if(!cafeOwner(id,e.getPlayer())||!id.equals(cafeAt(e.getBlockPlaced().getLocation()))){e.setCancelled(true);msg(e.getPlayer(),"Бочки ставятся только владельцем внутри кафе.");return;}String kind=income?"income":"stock";if(data.contains("cafes."+id+"."+kind+".world")){String oldWorld=data.getString("cafes."+id+"."+kind+".world");World ow=Bukkit.getWorld(oldWorld);boolean stillPlaced=ow!=null&&ow.getBlockAt(data.getInt("cafes."+id+"."+kind+".x"),data.getInt("cafes."+id+"."+kind+".y"),data.getInt("cafes."+id+"."+kind+".z")).getType()==Material.BARREL;if(stillPlaced){e.setCancelled(true);msg(e.getPlayer(),"Такая бочка уже установлена.");return;}data.set("cafes."+id+"."+kind,null);}Location l=e.getBlockPlaced().getLocation();String q="cafes."+id+"."+kind;data.set(q+".world",l.getWorld().getName());data.set(q+".x",l.getBlockX());data.set(q+".y",l.getBlockY());data.set(q+".z",l.getBlockZ());if(income){int preserved=data.getInt("cafes."+id+".replacementDiamonds",0);while(preserved>0){int stack=Math.min(64,preserved);var leftover=((org.bukkit.block.Barrel)e.getBlockPlaced().getState()).getInventory().addItem(new ItemStack(Material.DIAMOND,stack));for(ItemStack extra:leftover.values())data.set("cafes."+id+".replacementDiamonds",data.getInt("cafes."+id+".replacementDiamonds",0)+extra.getAmount());preserved-=stack;}data.set("cafes."+id+".replacementDiamonds",0);}saveData();msg(e.getPlayer(),income?"Бочка заработка установлена.":"Склад еды установлен.");}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeBarrelDrag(InventoryDragEvent e){Location l=e.getView().getTopInventory().getLocation();if(l==null)return;ConfigurationSection c=data.getConfigurationSection("cafes");if(c==null)return;for(String id:c.getKeys(false))for(String kind:List.of("stock","income")){String q="cafes."+id+"."+kind;if(!data.contains(q+".world")||!data.getString(q+".world").equals(l.getWorld().getName())||data.getInt(q+".x")!=l.getBlockX()||data.getInt(q+".y")!=l.getBlockY()||data.getInt(q+".z")!=l.getBlockZ())continue;Player p=(Player)e.getWhoClicked();if(!admin(p)&&!cafeOwner(id,p)){e.setCancelled(true);return;}for(var en:e.getNewItems().entrySet())if(en.getKey()<e.getView().getTopInventory().getSize()){ItemStack it=en.getValue();if(kind.equals("stock")&&!ordinaryBurger(it)&&!isFries(it)||kind.equals("income")&&it.getType()!=Material.DIAMOND){e.setCancelled(true);return;}}return;}}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeBarrelClick(InventoryClickEvent e){Location l=e.getView().getTopInventory().getLocation();if(l==null)return;ConfigurationSection c=data.getConfigurationSection("cafes");if(c==null)return;for(String id:c.getKeys(false))for(String kind:List.of("stock","income")){String q="cafes."+id+"."+kind;if(!data.contains(q+".world")||!data.getString(q+".world").equals(l.getWorld().getName())||data.getInt(q+".x")!=l.getBlockX()||data.getInt(q+".y")!=l.getBlockY()||data.getInt(q+".z")!=l.getBlockZ())continue;Player p=(Player)e.getWhoClicked();if(!admin(p)&&!cafeOwner(id,p)){e.setCancelled(true);return;}ItemStack cand=e.isShiftClick()?e.getCurrentItem():(e.getRawSlot()>=0&&e.getRawSlot()<e.getView().getTopInventory().getSize()?e.getCursor():null);if(cand!=null&&cand.getType()!=Material.AIR&&((kind.equals("stock")&&!ordinaryBurger(cand)&&!isFries(cand))||(kind.equals("income")&&cand.getType()!=Material.DIAMOND))){e.setCancelled(true);msg(p,kind.equals("stock")?"Склад принимает только обычные чикенбургеры.":"Бочка заработка принимает только алмазы.");}return;}}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeKitchenPlace(org.bukkit.event.block.BlockPlaceEvent e){ItemStack it=e.getItemInHand();if(it==null||!it.hasItemMeta()||!it.getItemMeta().getPersistentDataContainer().has(cafeKitchenKey,org.bukkit.persistence.PersistentDataType.BYTE))return;String id=cafeAt(e.getBlockPlaced().getLocation());if(id==null){e.setCancelled(true);msg(e.getPlayer(),"Стол ставится только внутри кафе.");return;}Location l=e.getBlockPlaced().getLocation();String q="cafes."+id+".kitchen";data.set(q+".world",l.getWorld().getName());data.set(q+".x",l.getBlockX());data.set(q+".y",l.getBlockY());data.set(q+".z",l.getBlockZ());saveData();}
    @EventHandler(priority=EventPriority.HIGHEST) public void cafeKitchenUse(PlayerInteractEvent e){if(e.getAction()!=Action.LEFT_CLICK_BLOCK||e.getClickedBlock()==null)return;Location l=e.getClickedBlock().getLocation();ConfigurationSection c=data.getConfigurationSection("cafes");if(c==null)return;for(String id:c.getKeys(false)){String q="cafes."+id+".kitchen";if(!data.contains(q+".world")||!data.getString(q+".world").equals(l.getWorld().getName())||data.getInt(q+".x")!=l.getBlockX()||data.getInt(q+".y")!=l.getBlockY()||data.getInt(q+".z")!=l.getBlockZ())continue;e.setCancelled(true);Player p=e.getPlayer();if(!cafeOwner(id,p)){msg(p,"Кухней может пользоваться владелец кафе.");return;}openCafeKitchen(p,id);return;}}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void cafeKitchenCraft(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof CafeMenuHolder h)||!h.kind.equals("kitchen"))return;
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p)||e.getRawSlot()<0||e.getRawSlot()>=27)return;
        if(!cafeOwner(h.id,p)||!h.id.equals(cafeAt(p.getLocation())))return;
        completeCafeCooking(h.id);
        int slot=e.getRawSlot();
        String base="cafes."+h.id+".fryer.",q="cafes."+h.id+".kitchenCooking.";
        if(slot==16){
            if(data.getLong(q+"burgerUntil",0)>0){msg(p,"Чикенбургер ещё готовится.");return;}
            ItemStack[] req={toastedBun(2),lettuce(1),new ItemStack(Material.COOKED_CHICKEN),sauce(1)};
            for(ItemStack r:req)if(countSimilar(p,r)<r.getAmount()){msg(p,"Не хватает ингредиентов для чикенбургера.");return;}
            for(ItemStack r:req)removeSimilar(p,r);
            data.set(q+"burgerUntil",System.currentTimeMillis()+10000L);saveData();msg(p,"Чикенбургер готовится. Подожди 10 секунд.");
        }else if(slot==18){
            int ready=data.getInt("cafes."+h.id+".kitchenReady.burgers",0);
            if(ready<1){msg(p,"Чикенбургер ещё не готов.");return;}
            data.set("cafes."+h.id+".kitchenReady.burgers",ready-1);saveData();giveCafeItem(p,createOrdinaryChickenBurger(1));msg(p,"Чикенбургер выдан.");
        }else if(slot==19){
            if(removeCustom(p,oilKey)){data.set(base+"oil",data.getInt(base+"oil",0)+3);saveData();msg(p,"Масло добавлено: +3 приготовления.");}
            else msg(p,"В инвентаре нет подсолнечного масла.");
        }else if(slot==21){
            if(removeCustom(p,slicesKey)){data.set(base+"slices",data.getInt(base+"slices",0)+1);saveData();msg(p,"Картофельные дольки добавлены.");}
            else msg(p,"В инвентаре нет картофельных долек.");
        }else if(slot==23){
            if(data.getLong(q+"friesUntil",0)>0){msg(p,"Картошка фри ещё жарится.");return;}
            int oil=data.getInt(base+"oil",0),slicesCount=data.getInt(base+"slices",0);
            if(oil<1){msg(p,"Сначала пополни масло.");return;}
            if(slicesCount<1){msg(p,"Сначала добавь картофельные дольки.");return;}
            data.set(base+"oil",oil-1);data.set(base+"slices",slicesCount-1);data.set(q+"friesUntil",System.currentTimeMillis()+10000L);saveData();msg(p,"Картошка фри жарится. Подожди 10 секунд.");
        }else if(slot==25){
            int ready=data.getInt(base+"ready",0);
            if(ready<1){msg(p,"Готовой картошки фри пока нет.");return;}
            data.set(base+"ready",ready-1);saveData();giveCafeItem(p,fries(1));msg(p,"Картошка фри выдана.");
        }
        openCafeKitchen(p,h.id);
    }
    private int countSimilar(Player p,ItemStack wanted){int n=0;for(ItemStack it:p.getInventory().getStorageContents())if(it!=null&&it.isSimilar(wanted))n+=it.getAmount();return n;}
    private void removeSimilar(Player p,ItemStack wanted){int left=wanted.getAmount();for(int i=0;i<36&&left>0;i++){ItemStack it=p.getInventory().getItem(i);if(it==null||!it.isSimilar(wanted))continue;int take=Math.min(left,it.getAmount());it.setAmount(it.getAmount()-take);left-=take;if(it.getAmount()==0)p.getInventory().setItem(i,null);}}
    private boolean removeCustom(Player p,NamespacedKey key){for(int i=0;i<36;i++){ItemStack it=p.getInventory().getItem(i);if(it==null||!it.hasItemMeta()||!it.getItemMeta().getPersistentDataContainer().has(key,org.bukkit.persistence.PersistentDataType.BYTE))continue;it.setAmount(it.getAmount()-1);if(it.getAmount()<=0)p.getInventory().setItem(i,null);return true;}return false;}
    private void completeCafeCooking(String id){
        String q="cafes."+id+".kitchenCooking.";
        long now=System.currentTimeMillis();
        if(data.getLong(q+"burgerUntil",0)>0&&data.getLong(q+"burgerUntil",0)<=now){
            data.set("cafes."+id+".kitchenReady.burgers",data.getInt("cafes."+id+".kitchenReady.burgers",0)+1);
            data.set(q+"burgerUntil",0L);
        }
        if(data.getLong(q+"friesUntil",0)>0&&data.getLong(q+"friesUntil",0)<=now){
            data.set("cafes."+id+".fryer.ready",data.getInt("cafes."+id+".fryer.ready",0)+1);
            data.set(q+"friesUntil",0L);
        }
    }
    private int cookingSeconds(long until){return until<=0?0:(int)Math.max(1,Math.ceil((until-System.currentTimeMillis())/1000.0));}
    private void refreshKitchenTimer(Player p,String id){
        Bukkit.getScheduler().runTaskTimer(this,task->{
            if(!p.isOnline()||!(p.getOpenInventory().getTopInventory().getHolder() instanceof CafeMenuHolder h)||!h.kind.equals("kitchen")||!h.id.equals(id)){task.cancel();return;}
            completeCafeCooking(id);
            String q="cafes."+id+".kitchenCooking.";
            long burgerUntil=data.getLong(q+"burgerUntil",0),friesUntil=data.getLong(q+"friesUntil",0);
            Inventory inv=p.getOpenInventory().getTopInventory();
            inv.setItem(16,menuButton(Material.COOKED_CHICKEN,burgerUntil>0?"Готовится: "+cookingSeconds(burgerUntil)+" сек.":"Начать чикенбургер","Готово: "+data.getInt("cafes."+id+".kitchenReady.burgers",0)));
            inv.setItem(18,menuButton(Material.COOKED_CHICKEN,"Забрать чикенбургер","Готово: "+data.getInt("cafes."+id+".kitchenReady.burgers",0)));
            String base="cafes."+id+".fryer.";
            inv.setItem(23,menuButton(Material.FURNACE,friesUntil>0?"Жарится: "+cookingSeconds(friesUntil)+" сек.":"Начать жарку","Масло: "+data.getInt(base+"oil",0)+" | Дольки: "+data.getInt(base+"slices",0)));
            inv.setItem(25,menuButton(Material.BAKED_POTATO,"Забрать фри","Готово: "+data.getInt(base+"ready",0)));
            if(burgerUntil==0&&friesUntil==0)task.cancel();
        },0L,20L);
    }
    private void openCafeKitchen(Player p,String id){
        completeCafeCooking(id);
        Inventory inv=Bukkit.createInventory(new CafeMenuHolder(id,"kitchen"),27,Component.text("Кухня кафе"));
        inv.setItem(10,toastedBun(2));inv.setItem(11,lettuce(1));inv.setItem(12,new ItemStack(Material.COOKED_CHICKEN));inv.setItem(13,sauce(1));
        String base="cafes."+id+".fryer.",q="cafes."+id+".kitchenCooking.";
        int oil=data.getInt(base+"oil",0),slicesCount=data.getInt(base+"slices",0),ready=data.getInt(base+"ready",0);
        long burgerUntil=data.getLong(q+"burgerUntil",0),friesUntil=data.getLong(q+"friesUntil",0);
        inv.setItem(16,menuButton(Material.COOKED_CHICKEN,burgerUntil>0?"Готовится: "+cookingSeconds(burgerUntil)+" сек.":"Начать чикенбургер","Готово: "+data.getInt("cafes."+id+".kitchenReady.burgers",0)));
        inv.setItem(18,menuButton(Material.COOKED_CHICKEN,"Забрать чикенбургер","Готово: "+data.getInt("cafes."+id+".kitchenReady.burgers",0)));
        inv.setItem(19,menuButton(Material.HONEY_BOTTLE,"Пополнить масло","В инвентаре: "+countCustom(p,oilKey)+" | В баке: "+oil+" порц."));
        inv.setItem(21,menuButton(Material.POTATO,"Добавить дольки","В инвентаре: "+countCustom(p,slicesKey)+" | В аппарате: "+slicesCount));
        inv.setItem(23,menuButton(Material.FURNACE,friesUntil>0?"Жарится: "+cookingSeconds(friesUntil)+" сек.":"Начать жарку","Масло: "+oil+" | Дольки: "+slicesCount));
        inv.setItem(25,menuButton(Material.BAKED_POTATO,"Забрать фри","Готово: "+ready));
        p.openInventory(inv);
        if(burgerUntil>0||friesUntil>0)refreshKitchenTimer(p,id);
    }
    private int countCustom(Player p,NamespacedKey key){int n=0;for(ItemStack it:p.getInventory().getStorageContents())if(it!=null&&it.hasItemMeta()&&it.getItemMeta().getPersistentDataContainer().has(key,org.bukkit.persistence.PersistentDataType.BYTE))n+=it.getAmount();return n;}
    private ItemStack menuButton(Material mat,String name,String lore){ItemStack i=new ItemStack(mat);var m=i.getItemMeta();m.displayName(Component.text(name));m.lore(List.of(Component.text(lore)));i.setItemMeta(m);return i;}


    private org.bukkit.block.Barrel findTreasuryBarrel() {
        if(!data.contains("treasury.location.world")) return null;
        World world=Bukkit.getWorld(data.getString("treasury.location.world",""));
        if(world==null) return null;
        Block block=world.getBlockAt(data.getInt("treasury.location.x"),data.getInt("treasury.location.y"),data.getInt("treasury.location.z"));
        if(block.getType()!=Material.BARREL) return null;
        BlockState state=block.getState();
        return state instanceof org.bukkit.block.Barrel barrel ? barrel : null;
    }
    private boolean isTreasuryBlock(Block block) {
        return data.contains("treasury.location.world") && block.getWorld().getName().equals(data.getString("treasury.location.world")) &&
            block.getX()==data.getInt("treasury.location.x") && block.getY()==data.getInt("treasury.location.y") &&
            block.getZ()==data.getInt("treasury.location.z");
    }
    private List<ItemStack> treasuryPendingItems() {
        List<ItemStack> result=new ArrayList<>();
        for(Object value:data.getList("treasury.pendingItems",Collections.emptyList()))
            if(value instanceof ItemStack item && item.getType()!=Material.AIR) result.add(item.clone());
        return result;
    }
    private void saveTreasuryPendingItems(List<ItemStack> items) {
        data.set("treasury.pendingItems",items);
    }
    private boolean isTreasuryInventory(Inventory inventory) {
        Location location=inventory.getLocation();
        if(location==null || !data.contains("treasury.location.world"))return false;
        return location.getWorld()!=null && location.getWorld().getName().equals(data.getString("treasury.location.world")) &&
            location.getBlockX()==data.getInt("treasury.location.x") && location.getBlockY()==data.getInt("treasury.location.y") &&
            location.getBlockZ()==data.getInt("treasury.location.z");
    }
    private void flushTreasuryPending() {
        List<ItemStack> pending=treasuryPendingItems();
        if(pending.isEmpty())return;
        if(!data.contains("treasury.location.world"))return;
        World world=Bukkit.getWorld(data.getString("treasury.location.world",""));
        if(world==null)return;
        int x=data.getInt("treasury.location.x"), y=data.getInt("treasury.location.y"), z=data.getInt("treasury.location.z");
        // Resolve the live block inventory on the server thread. A detached BlockState
        // snapshot can accept items without the world inventory reflecting the change.
        Block block=world.getBlockAt(x,y,z);
        if(block.getType()!=Material.BARREL) {
            getLogger().warning("Treasury location is not a barrel: "+world.getName()+" "+x+", "+y+", "+z+" (found "+block.getType()+").");
            return;
        }
        Inventory inventory=block.getState() instanceof org.bukkit.block.Barrel barrel ? barrel.getInventory() : null;
        if(inventory==null)return;
        List<ItemStack> overflow=new ArrayList<>();
        for(ItemStack item:pending) {
            Map<Integer,ItemStack> left=inventory.addItem(item.clone());
            overflow.addAll(left.values());
        }
        // Persist the live block state first. Keep the queue untouched if update fails.
        BlockState state=block.getState();
        if(!(state instanceof org.bukkit.block.Barrel barrelState) || !barrelState.update(true)) {
            getLogger().warning("Treasury barrel inventory update failed; keeping queued diamonds.");
            return;
        }
        saveTreasuryPendingItems(overflow);
        saveData();
    }
    @EventHandler public void onTreasuryHopperMove(org.bukkit.event.inventory.InventoryMoveItemEvent e) {
        if(!isTreasuryInventory(e.getSource()))return;
        Bukkit.getScheduler().runTask(this,this::flushTreasuryPending);
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onTreasuryOpen(InventoryOpenEvent e) {
        if(!isTreasuryInventory(e.getInventory()))return;
        if(!(e.getPlayer() instanceof Player player) || !admin(player)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(ChatColor.GOLD+"[Diamond SMP] "+ChatColor.RESET+"Открывать казну могут только администраторы.");
        }
    }
    @EventHandler public void onTreasuryManualTake(InventoryClickEvent e) {
        if(!isTreasuryInventory(e.getView().getTopInventory()))return;
        Bukkit.getScheduler().runTask(this,this::flushTreasuryPending);
    }

    private void depositTreasuryDiamonds(int amount) {
        if(amount<=0)return;
        // Persist the deposit first. If the barrel is unloaded/full or its state
        // cannot be saved this tick, the diamonds remain queued instead of vanishing.
        List<ItemStack> pending=treasuryPendingItems();
        int left=amount;
        while(left>0) {
            int stack=Math.min(left,Material.DIAMOND.getMaxStackSize());
            pending.add(new ItemStack(Material.DIAMOND,stack));
            left-=stack;
        }
        saveTreasuryPendingItems(pending);
        saveData();
        flushTreasuryPending();
    }
    @EventHandler
    public void onSpecialVillagerClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if(!(e.getRightClicked() instanceof org.bukkit.entity.Villager v))return;
        Player p=e.getPlayer();
        if(v.getScoreboardTags().contains("prisoneconomy_ticket_villager")) {
            e.setCancelled(true); long now=System.currentTimeMillis(), next=data.getLong("tickets.cooldown."+p.getUniqueId(),0L);
            if(now<next){msg(p,"Новый талончик можно получить через "+Math.max(1,(next-now+59999)/60000)+" мин.");return;}
            String id; do{id=String.format(Locale.ROOT,"%08d",new Random().nextInt(100000000));}while(data.contains("tickets.active."+id));
            String path="tickets.active."+id; data.set(path+".owner",p.getUniqueId().toString());data.set(path+".expires",now+3600000L);data.set("tickets.cooldown."+p.getUniqueId(),now+3600000L);
            ItemStack ticket=new ItemStack(Material.PAPER); var meta=ticket.getItemMeta();meta.displayName(Component.text("Талон №"+id));
            meta.lore(List.of(Component.text("Владелец: "+p.getName()),Component.text("Действителен 1 час"),Component.text("Для регистрации ИП/ООО и заявки на кредит")));
            meta.getPersistentDataContainer().set(new NamespacedKey("prisoneconomy","ticket_id"),org.bukkit.persistence.PersistentDataType.STRING,id);ticket.setItemMeta(meta);
            giveBack(p,ticket);saveData();msg(p,"Твой талончик: "+id+". Действует 1 час, получить следующий можно через час.");return;
        }
        if(v.getScoreboardTags().contains("prisoneconomy_application_villager")) {
            e.setCancelled(true); long now=System.currentTimeMillis(), next=data.getLong("applications.cooldown."+p.getUniqueId(),0L);
            if(now<next){msg(p,"Книгу можно получить через "+Math.max(1,(next-now+59999)/60000)+" мин.");return;}
            ItemStack book=new ItemStack(Material.WRITABLE_BOOK); var meta=(org.bukkit.inventory.meta.BookMeta)book.getItemMeta();
            meta.setTitle("Заявление");meta.setAuthor(p.getName());meta.setPages(List.of("ЗАЯВЛЕНИЕ\n\nОт кого: "+p.getName()+"\n\nТекст заявления:\n\n"));
            book.setItemMeta(meta);giveBack(p,book);data.set("applications.cooldown."+p.getUniqueId(),now+1200000L);saveData();
            msg(p,"Выдана книга для заявления. Следующую можно получить через 20 минут.");return;
        }
    }

    private UUID resolveTicketOwner(String token) {
        String id=token.startsWith("талон:")?token.substring(6):token; String path="tickets.active."+id;
        if(!id.matches("[0-9]{8}")||!data.contains(path))return null;
        if(data.getLong(path+".expires")<System.currentTimeMillis()){data.set(path,null);saveData();return null;}
        try{return UUID.fromString(data.getString(path+".owner"));}catch(Exception ex){return null;}
    }
    private void consumeTicket(String token) {String id=token.startsWith("талон:")?token.substring(6):token;data.set("tickets.active."+id,null);saveData();}

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void onCustomVillagerTrade(io.papermc.paper.event.player.PlayerTradeEvent e) {
        org.bukkit.entity.AbstractVillager villager=e.getMerchant();
        if(villager==null || !villager.getScoreboardTags().contains("prisoneconomy_admin_killable"))return;
        int diamondsReceived=0;
        for(ItemStack ingredient:e.getTrade().getIngredients())
            if(ingredient!=null && ingredient.getType()==Material.DIAMOND) diamondsReceived+=ingredient.getAmount();
        if(diamondsReceived>0) {
            // Let Paper finish applying the villager trade before touching the treasury inventory.
            final int deposit=diamondsReceived;
            Bukkit.getScheduler().runTask(this,()->depositTreasuryDiamonds(deposit));
            msg(e.getPlayer(),"Получено алмазов для казны: "+diamondsReceived+". Зачисление выполняется.");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onApplicationBoxPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        ItemStack hand=e.getItemInHand();
        if(!hand.hasItemMeta() || !hand.getItemMeta().getPersistentDataContainer().has(applicationBoxKey,org.bukkit.persistence.PersistentDataType.BYTE))return;
        Block block=e.getBlockPlaced();
        Block above=block.getRelative(0,1,0);
        if(above.getType()!=Material.AIR) { e.setCancelled(true); msg(e.getPlayer(),"Над бочкой должно быть свободное место для воронки."); return; }
        if(data.contains("applicationBox.location.world")) { e.setCancelled(true); msg(e.getPlayer(),"Ящик заявлений уже установлен."); return; }
        Bukkit.getScheduler().runTask(this,()->{
            if(block.getType()!=Material.BARREL)return;
            above.setType(Material.HOPPER);
            var hopperData=(org.bukkit.block.data.type.Hopper)above.getBlockData();
            hopperData.setFacing(org.bukkit.block.BlockFace.DOWN);
            above.setBlockData(hopperData);
            data.set("applicationBox.location.world",block.getWorld().getName());
            data.set("applicationBox.location.x",block.getX());
            data.set("applicationBox.location.y",block.getY());
            data.set("applicationBox.location.z",block.getZ());
            saveData();
            msg(e.getPlayer(),"Ящик заявлений установлен: воронка сверху, бочка снизу. Принимаются только книги.");
        });
    }
    private boolean isApplicationBoxBarrel(Inventory inv) {
        Location at=inv.getLocation();
        return at!=null && data.contains("applicationBox.location.world")
            && at.getWorld()!=null && at.getWorld().getName().equals(data.getString("applicationBox.location.world"))
            && at.getBlockX()==data.getInt("applicationBox.location.x")
            && at.getBlockY()==data.getInt("applicationBox.location.y")
            && at.getBlockZ()==data.getInt("applicationBox.location.z");
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onApplicationBoxBarrelOpen(InventoryOpenEvent e) {
        if(isApplicationBoxBarrel(e.getInventory()) && (!(e.getPlayer() instanceof Player p) || !admin(p))) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(ChatColor.GOLD+"[Diamond SMP] "+ChatColor.RESET+"Бочка предназначена только для хранения заявлений.");
        }
    }
    private boolean isApplicationBoxHopper(Inventory inv) {
        Location at=inv.getLocation();
        return at!=null && data.contains("applicationBox.location.world")
            && at.getWorld()!=null && at.getWorld().getName().equals(data.getString("applicationBox.location.world"))
            && at.getBlockX()==data.getInt("applicationBox.location.x")
            && at.getBlockY()==data.getInt("applicationBox.location.y")+1
            && at.getBlockZ()==data.getInt("applicationBox.location.z");
    }
    private boolean isApplicationBook(ItemStack item) {
        return item!=null && (item.getType()==Material.WRITABLE_BOOK || item.getType()==Material.WRITTEN_BOOK || item.getType()==Material.BOOK);
    }
    private void alertApplicationSubmission(Player sender, ItemStack item) {
        String kind=switch(item.getType()) {
            case WRITABLE_BOOK -> "книгу и перо";
            case WRITTEN_BOOK -> "подписанную книгу";
            default -> "обычную книгу";
        };
        Component line=Component.text("[Diamond SMP] Игрок "+sender.getName()+" отправил заявление ("+kind+").");
        for(Player viewer:Bukkit.getOnlinePlayers()) if(admin(viewer)) viewer.sendMessage(line);
        msg(sender,"Заявление отправлено администраторам.");
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onApplicationBoxClick(InventoryClickEvent e) {
        Inventory top=e.getView().getTopInventory();
        if(!isApplicationBoxHopper(top))return;
        if(!admin((CommandSender)e.getWhoClicked()) && e.getRawSlot()>=0 && e.getRawSlot()<top.getSize() && e.getCurrentItem()!=null && e.getCurrentItem().getType()!=Material.AIR) { e.setCancelled(true); return; }
        ItemStack candidate=e.isShiftClick() ? e.getCurrentItem() : (e.getRawSlot()>=0 && e.getRawSlot()<top.getSize() ? e.getCursor() : null);
        if(candidate!=null && candidate.getType()!=Material.AIR && !isApplicationBook(candidate)) {
            e.setCancelled(true);
            if(e.getWhoClicked() instanceof Player p) msg(p,"В ящик заявлений можно класть только книгу, подписанную книгу или книгу и перо.");
            return;
        }
        if(candidate==null || !isApplicationBook(candidate) || !(e.getWhoClicked() instanceof Player player))return;
        ItemStack submitted=candidate.clone();
        Bukkit.getScheduler().runTask(this,()->{if(player.isOnline()) alertApplicationSubmission(player,submitted);});
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onApplicationBoxDrag(InventoryDragEvent e) {
        Inventory top=e.getView().getTopInventory();
        if(!isApplicationBoxHopper(top))return;
        boolean hasBook=false;
        for(var entry:e.getNewItems().entrySet()) if(entry.getKey()<top.getSize()) {
            if(!isApplicationBook(entry.getValue())) {
                e.setCancelled(true);
                if(e.getWhoClicked() instanceof Player p) msg(p,"В ящик заявлений можно класть только книги, подписанные книги или книги и перо.");
                return;
            }
            hasBook=true;
        }
        if(hasBook && e.getWhoClicked() instanceof Player player) {
            ItemStack sample=e.getNewItems().values().stream().filter(this::isApplicationBook).findFirst().orElse(null);
            if(sample!=null) {
                ItemStack submitted=sample.clone();
                Bukkit.getScheduler().runTask(this,()->{if(player.isOnline())alertApplicationSubmission(player,submitted);});
            }
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onApplicationBoxHopperPickup(org.bukkit.event.inventory.InventoryPickupItemEvent e) {
        if(!isApplicationBoxHopper(e.getInventory())) return;
        org.bukkit.entity.Item dropped=e.getItem();
        ItemStack submitted=dropped.getItemStack();
        if(!isApplicationBook(submitted)) {
            e.setCancelled(true);
            return;
        }
        java.util.UUID thrower=dropped.getThrower();
        Player sender=thrower==null?null:Bukkit.getPlayer(thrower);
        String senderName=sender==null?"Неизвестный игрок":sender.getName();
        String kind=switch(submitted.getType()) {
            case WRITABLE_BOOK -> "книгу и перо";
            case WRITTEN_BOOK -> "подписанную книгу";
            default -> "обычную книгу";
        };
        Component line=Component.text("[Diamond SMP] Игрок "+senderName+" отправил заявление ("+kind+") через воронку.");
        for(Player viewer:Bukkit.getOnlinePlayers()) if(admin(viewer)) viewer.sendMessage(line);
        if(sender!=null && sender.isOnline()) msg(sender,"Заявление отправлено администраторам.");
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onApplicationBoxHopperMove(org.bukkit.event.inventory.InventoryMoveItemEvent e) {
        if(isApplicationBoxBarrel(e.getDestination()) &&
            (!isApplicationBoxHopper(e.getSource()) || !isApplicationBook(e.getItem()))) {
            e.setCancelled(true);
            return;
        }
        if(isApplicationBoxHopper(e.getSource()) && !isApplicationBook(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onTreasuryPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        ItemStack hand=e.getItemInHand();
        if(!hand.hasItemMeta() || !hand.getItemMeta().getPersistentDataContainer().has(treasuryKey,org.bukkit.persistence.PersistentDataType.BYTE))return;
        org.bukkit.block.Barrel existing=findTreasuryBarrel();
        if(existing!=null) { e.setCancelled(true); msg(e.getPlayer(),"Казна уже установлена в другом месте."); return; }
        Block block=e.getBlockPlaced();
        BlockState state=block.getState();
        if(!(state instanceof org.bukkit.block.Barrel barrel)) { e.setCancelled(true); return; }
        data.set("treasury.location.world",block.getWorld().getName());
        data.set("treasury.location.x",block.getX()); data.set("treasury.location.y",block.getY()); data.set("treasury.location.z",block.getZ());
        data.set("treasury.itemIssued",false);
        saveData();
        Bukkit.getScheduler().runTask(this, this::flushTreasuryPending);
        msg(e.getPlayer(),"Казна установлена. Алмазы жителей будут поступать сюда; их можно забирать воронкой.");
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onTreasuryBreak(org.bukkit.event.block.BlockBreakEvent e) {
        Block block=e.getBlock();
        if(block.getType()!=Material.BARREL || !isTreasuryBlock(block) || !(block.getState() instanceof org.bukkit.block.Barrel barrel))return;
        if(!admin(e.getPlayer())) { e.setCancelled(true); msg(e.getPlayer(),"Казну может разрушить только администратор."); return; }
        List<ItemStack> pending=treasuryPendingItems();
        for(ItemStack item:barrel.getInventory().getContents()) if(item!=null && item.getType()!=Material.AIR) pending.add(item.clone());
        saveTreasuryPendingItems(pending);
        data.set("treasury.location",null); data.set("treasury.itemIssued",false); saveData();
        e.setCancelled(true);
        block.setType(Material.AIR);
        msg(e.getPlayer(),"Казна снята. Всё содержимое сохранено; новую бочку можно получить командой /казна.");
    }

    private static final class TradeSession {
        UUID one, two; Inventory inv; boolean oneOk=false, twoOk=false, finished=false;
        TradeSession(UUID a, UUID b) { one=a; two=b; }
    }
    private static final class TradeHolder implements InventoryHolder {
        final TradeSession session; TradeHolder(TradeSession s){session=s;}
        public Inventory getInventory(){return session.inv;}
    }
    private static final class VillagerHolder implements InventoryHolder {
        public Inventory getInventory(){return null;}
    }
    private static final int[] VILLAGER_BUY_SLOTS = {10,11,12,13,14,15,16};
    private static final int[] VILLAGER_SELL_SLOTS = {28,29,30,31,32,33,34};

    private void openVillagerSetup(Player p) {
        Inventory inv=Bukkit.createInventory(new VillagerHolder(),54,Component.text("Создание жителя — до 7 сделок"));
        ItemStack buyInfo=new ItemStack(Material.PAPER);
        var bm=buyInfo.getItemMeta();
        bm.displayName(Component.text("Верхний ряд: что житель покупает"));
        buyInfo.setItemMeta(bm);
        inv.setItem(4,buyInfo);
        ItemStack sellInfo=new ItemStack(Material.PAPER);
        var sm=sellInfo.getItemMeta();
        sm.displayName(Component.text("Нижний ряд: что житель продаёт"));
        sellInfo.setItemMeta(sm);
        inv.setItem(22,sellInfo);
        ItemStack ok=new ItemStack(Material.LIME_DYE);
        var meta=ok.getItemMeta();
        meta.displayName(Component.text("Создать жителя"));
        ok.setItemMeta(meta);
        inv.setItem(49,ok);
        p.openInventory(inv);
        msg(p,"Настрой до 7 сделок: верхний ряд — предметы, которые житель покупает; нижний — что отдаёт. Пара в одинаковом столбце = одна сделка. Можно заполнить хоть 1, хоть 7 пар. Предметы после создания вернутся.");
    }
    private void startTrade(Player a, Player b) {
        if(a.equals(b)||activeTrades.containsKey(a.getUniqueId())||activeTrades.containsKey(b.getUniqueId())) { msg(a,"Один из игроков уже участвует в обмене."); return; }
        String typeA=data.getString("businesses."+a.getUniqueId()+".type","");
        String typeB=data.getString("businesses."+b.getUniqueId()+".type","");
        boolean businessA=typeA.equals("ИП")||typeA.equals("ООО");
        boolean businessB=typeB.equals("ИП")||typeB.equals("ООО");
        if(businessB&&!businessA){msg(a,"ИП/ООО должны сами начинать трейд из своего ларька.");msg(b,"Попроси второго игрока начать трейд, находясь рядом с твоим ларьком.");return;}
        if(businessA) {
            String shop=shopAt(a.getLocation());
            if(shop==null || !a.getUniqueId().toString().equals(data.getString("shops."+shop+".owner","")) || !hasShopAccess(shop,a.getUniqueId())) {
                msg(a,"Начать бизнес-трейд можно только внутри собственного арендованного ларька.");return;
            }
            if(businessB){msg(a,"Обмен между двумя ИП/ООО не поддерживается.");return;}
            if(!withinShopDistance(b.getLocation(),shop,5.0)){msg(a,"Второй игрок должен находиться не дальше 5 блоков от твоего ларька.");msg(b,"Подойди в радиус 5 блоков от ларька, чтобы принять трейд.");return;}
        }
        TradeSession t=new TradeSession(a.getUniqueId(),b.getUniqueId());
        t.inv=Bukkit.createInventory(new TradeHolder(t),54,Component.text("Обмен: "+a.getName()+" ↔ "+b.getName()));
        ItemStack confirm=new ItemStack(Material.LIME_CONCRETE); var m=confirm.getItemMeta(); m.displayName(Component.text("Подтвердить обмен")); confirm.setItemMeta(m);
        t.inv.setItem(22,confirm); t.inv.setItem(31,confirm.clone());
        activeTrades.put(t.one,t); activeTrades.put(t.two,t);
        a.openInventory(t.inv); b.openInventory(t.inv);
        msg(a,"Обмен открыт. Твои слоты: 0–20."); msg(b,"Обмен открыт. Твои слоты: 33–53.");
    }
    private boolean isBusiness(Player p) {
        String type=data.getString("businesses."+p.getUniqueId()+".type","");
        return type.equals("ИП")||type.equals("ООО");
    }
    private boolean restrictedTradeItem(ItemStack it, Player receiver) {
        if(it==null)return false;
        Material m=it.getType();
        boolean restricted=m==Material.DIAMOND||m==Material.NETHERITE_INGOT||m==Material.IRON_INGOT||m==Material.GOLD_INGOT||m==Material.EMERALD;
        if(!restricted)return false;
        if(m==Material.DIAMOND && isBusiness(receiver))return false;
        return true;
    }
    private boolean withinShopDistance(Location at,String shop,double radius) {
        Location[] box=shopRegion(shop);
        if(box==null||at.getWorld()!=box[0].getWorld())return false;
        double x=Math.max(box[0].getBlockX(),Math.min(at.getX(),box[1].getBlockX()+1.0));
        double y=Math.max(box[0].getBlockY(),Math.min(at.getY(),box[1].getBlockY()+1.0));
        double z=Math.max(box[0].getBlockZ(),Math.min(at.getZ(),box[1].getBlockZ()+1.0));
        return at.distanceSquared(new Location(at.getWorld(),x,y,z))<=radius*radius;
    }
    private void abortTrade(TradeSession t) {
        if(t.finished)return; t.finished=true;
        Player a=Bukkit.getPlayer(t.one), b=Bukkit.getPlayer(t.two);
        for(int i=0;i<54;i++) {
            if(i==22||i==31)continue;
            ItemStack it=t.inv.getItem(i); if(it==null)continue;
            Player owner=i<=20?a:(i>=33?b:null);
            if(owner!=null) { var over=owner.getInventory().addItem(it.clone()); for(ItemStack x:over.values())owner.getWorld().dropItemNaturally(owner.getLocation(),x); }
        }
        activeTrades.remove(t.one); activeTrades.remove(t.two);
        if(a!=null){a.closeInventory();msg(a,"Обмен отменён, предметы возвращены.");}
        if(b!=null){b.closeInventory();msg(b,"Обмен отменён, предметы возвращены.");}
    }
    private void completeTrade(TradeSession t) {
        Player a=Bukkit.getPlayer(t.one), b=Bukkit.getPlayer(t.two);
        if(a==null||b==null){abortTrade(t);return;}
        if(isBusiness(a)) {
            String shop=shopAt(a.getLocation());
            if(shop==null || !a.getUniqueId().toString().equals(data.getString("shops."+shop+".owner","")) ||
               !hasShopAccess(shop,a.getUniqueId()) || !withinShopDistance(b.getLocation(),shop,5.0)) {
                msg(a,"Условия бизнес-трейда больше не соблюдаются. Обмен отменён.");
                msg(b,"Условия бизнес-трейда больше не соблюдаются. Обмен отменён.");
                abortTrade(t);return;
            }
        }
        List<ItemStack> fromA=new ArrayList<>(), fromB=new ArrayList<>();
        for(int i=0;i<=20;i++)if(t.inv.getItem(i)!=null)fromA.add(t.inv.getItem(i).clone());
        for(int i=33;i<=53;i++)if(t.inv.getItem(i)!=null)fromB.add(t.inv.getItem(i).clone());
        for(ItemStack it:fromA)if(restrictedTradeItem(it,b)){msg(a,"Игрок "+b.getName()+" не может получать этот предмет.");msg(b,"Обмен отменён: запрещённый предмет.");abortTrade(t);return;}
        for(ItemStack it:fromB)if(restrictedTradeItem(it,a)){msg(b,"Игрок "+a.getName()+" не может получать этот предмет.");msg(a,"Обмен отменён: запрещённый предмет.");abortTrade(t);return;}
        if(isBusiness(a)&&fromA.stream().anyMatch(it->it!=null&&it.getType()==Material.DIAMOND)) {msg(a,"ИП/ООО не могут предлагать алмазы в трейде.");abortTrade(t);return;}
        if(isBusiness(b)&&fromB.stream().anyMatch(it->it!=null&&it.getType()==Material.DIAMOND)) {msg(b,"ИП/ООО не могут предлагать алмазы в трейде.");abortTrade(t);return;}
        t.finished=true; t.inv.clear(); activeTrades.remove(t.one);activeTrades.remove(t.two);
        int taxToB=taxBusinessDiamonds(fromA,b);
        int taxToA=taxBusinessDiamonds(fromB,a);
        for(ItemStack it:fromA){var over=b.getInventory().addItem(it);for(ItemStack x:over.values())b.getWorld().dropItemNaturally(b.getLocation(),x);}
        for(ItemStack it:fromB){var over=a.getInventory().addItem(it);for(ItemStack x:over.values())a.getWorld().dropItemNaturally(a.getLocation(),x);}
        int totalTax=taxToA+taxToB;
        if(totalTax>0){depositTreasuryDiamonds(totalTax);msg(a,"Налог бизнеса в казну: "+taxToB+" алм.");msg(b,"Налог бизнеса в казну: "+taxToA+" алм.");}
        a.closeInventory();b.closeInventory();msg(a,"Обмен завершён.");msg(b,"Обмен завершён.");
    }
    @EventHandler public void onTradeClick(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof TradeHolder h))return;
        TradeSession t=h.session; if(t.finished){e.setCancelled(true);return;}
        if(!(e.getWhoClicked() instanceof Player p)){e.setCancelled(true);return;}
        int raw=e.getRawSlot(), slot=e.getSlot();
        boolean first=p.getUniqueId().equals(t.one);
        if(!first&&!p.getUniqueId().equals(t.two)){e.setCancelled(true);return;}
        if(raw<0){e.setCancelled(true);return;}
        if(raw>=54)return;
        if(raw==22||raw==31||raw>=21&&raw<=32){e.setCancelled(true);if(raw==(first?22:31)){
            if(first)t.oneOk=true;else t.twoOk=true;
            msg(p,"Ты подтвердил обмен.");
            if(t.oneOk&&t.twoOk)completeTrade(t);
            else {Player other=Bukkit.getPlayer(first?t.two:t.one);if(other!=null)msg(other,"Второй игрок подтвердил обмен.");}
        }return;}
        boolean own=first?raw<=20:raw>=33;
        if(!own){e.setCancelled(true);return;}
        if(isBusiness(p) && e.getCursor()!=null && e.getCursor().getType()==Material.DIAMOND) {e.setCancelled(true);msg(p,"ИП/ООО не могут предлагать алмазы в трейде.");return;}
        ItemStack current=e.getCurrentItem();
        if(isBusiness(p) && current!=null && current.getType()==Material.DIAMOND && (e.getClick()==ClickType.LEFT||e.getClick()==ClickType.RIGHT)) {e.setCancelled(true);msg(p,"ИП/ООО не могут предлагать алмазы в трейде.");return;}
        if(e.isShiftClick()||e.getClick().isKeyboardClick()||e.getClick()==ClickType.DOUBLE_CLICK){e.setCancelled(true);return;}
        Bukkit.getScheduler().runTask(this,()->{if(!t.finished){t.oneOk=false;t.twoOk=false;}});
    }
    @EventHandler public void onTradeDrag(InventoryDragEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof TradeHolder h))return;
        boolean first=e.getWhoClicked().getUniqueId().equals(h.session.one);
        for(int raw:e.getRawSlots())if(raw<54 && (raw>=21&&raw<=32 || (first?raw>20:raw<33))){e.setCancelled(true);return;}
        Bukkit.getScheduler().runTask(this,()->{if(!h.session.finished){h.session.oneOk=false;h.session.twoOk=false;}});
    }
    @EventHandler public void onTradeClose(InventoryCloseEvent e) {
        if(e.getView().getTopInventory().getHolder() instanceof TradeHolder h && !h.session.finished) abortTrade(h.session);
    }
    private int taxBusinessDiamonds(List<ItemStack> incoming,Player receiver) {
        if(!isBusiness(receiver))return 0;
        String shop=shopAt(receiver.getLocation());
        if(shop==null || !receiver.getUniqueId().toString().equals(data.getString("shops."+shop+".owner","")))return 0;
        int percent=Math.max(0,Math.min(100,data.getInt("shops."+shop+".commissionPercent",0)));
        int total=0;for(ItemStack it:incoming)if(it!=null&&it.getType()==Material.DIAMOND)total+=it.getAmount();
        int tax=total*percent/100,left=tax;
        for(ItemStack it:incoming)if(it!=null&&it.getType()==Material.DIAMOND&&left>0){
            int take=Math.min(left,it.getAmount());it.setAmount(it.getAmount()-take);left-=take;
        }
        incoming.removeIf(it->it==null||it.getType()==Material.AIR||it.getAmount()<=0);
        return tax;
    }
    private void giveBack(Player p, ItemStack item) {
        if(item==null||item.getType()==Material.AIR)return;
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(item.clone());
        for(ItemStack extra:overflow.values())p.getWorld().dropItemNaturally(p.getLocation(),extra);
    }
    private boolean villagerTradeSlot(int slot) {
        for(int value:VILLAGER_BUY_SLOTS) if(value==slot)return true;
        for(int value:VILLAGER_SELL_SLOTS) if(value==slot)return true;
        return false;
    }
    private void returnVillagerInputs(Player p, Inventory inv) {
        for(int slot:VILLAGER_BUY_SLOTS) {
            ItemStack item=inv.getItem(slot);
            inv.setItem(slot,null);
            giveBack(p,item);
        }
        for(int slot:VILLAGER_SELL_SLOTS) {
            ItemStack item=inv.getItem(slot);
            inv.setItem(slot,null);
            giveBack(p,item);
        }
    }
    @EventHandler public void onVillagerSetupClick(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof VillagerHolder))return;
        int raw=e.getRawSlot();
        if(raw<0){e.setCancelled(true);return;}
        if(raw>=54) {
            if(e.isShiftClick()||e.getClick().isKeyboardClick()||e.getClick()==ClickType.DOUBLE_CLICK||
               e.getClick()==ClickType.DROP||e.getClick()==ClickType.CONTROL_DROP)e.setCancelled(true);
            return;
        }
        if(raw==49) {
            e.setCancelled(true);
            if(!(e.getWhoClicked() instanceof Player p))return;
            List<MerchantRecipe> recipes=new ArrayList<>();
            for(int i=0;i<7;i++) {
                ItemStack buy=e.getView().getTopInventory().getItem(VILLAGER_BUY_SLOTS[i]);
                ItemStack sell=e.getView().getTopInventory().getItem(VILLAGER_SELL_SLOTS[i]);
                boolean hasBuy=buy!=null&&buy.getType()!=Material.AIR;
                boolean hasSell=sell!=null&&sell.getType()!=Material.AIR;
                if(hasBuy!=hasSell) {
                    msg(p,"В сделке №"+(i+1)+" заполнена только одна сторона. Заполни оба слота или оставь оба пустыми.");
                    return;
                }
                if(hasBuy) {
                    MerchantRecipe recipe=new MerchantRecipe(sell.clone(),999999);
                    recipe.addIngredient(buy.clone());
                    recipes.add(recipe);
                }
            }
            if(recipes.isEmpty()){msg(p,"Добавь хотя бы одну полную пару предметов.");return;}
            Inventory inv=e.getView().getTopInventory();
            returnVillagerInputs(p,inv);
            org.bukkit.entity.Villager v=(org.bukkit.entity.Villager)p.getWorld().spawnEntity(p.getLocation(),org.bukkit.entity.EntityType.VILLAGER);
            v.setAI(false); v.setAware(false); v.setCollidable(false); v.setInvulnerable(true); v.addScoreboardTag("prisoneconomy_admin_killable");
            v.setPersistent(true); v.setRemoveWhenFarAway(false); v.setCanPickupItems(false);
            v.setRecipes(recipes);
            p.closeInventory();
            msg(p,"Житель создан. Добавлено сделок: "+recipes.size()+". Предметы настройки возвращены.");
            return;
        }
        if(villagerTradeSlot(raw)) {
            if(e.isShiftClick()||e.getClick().isKeyboardClick()||e.getClick()==ClickType.DOUBLE_CLICK||
               e.getClick()==ClickType.DROP||e.getClick()==ClickType.CONTROL_DROP)e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
    }
    @EventHandler public void onVillagerSetupDrag(InventoryDragEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof VillagerHolder))return;
        for(int raw:e.getRawSlots())if(raw<54&&!villagerTradeSlot(raw)){e.setCancelled(true);return;}
    }
    @EventHandler public void onVillagerSetupClose(InventoryCloseEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof VillagerHolder))return;
        if(!(e.getPlayer() instanceof Player p))return;
        returnVillagerInputs(p,e.getView().getTopInventory());
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST)
    public void onTraderDamage(org.bukkit.event.entity.EntityDamageEvent e) {
        if(!(e.getEntity() instanceof org.bukkit.entity.Villager v))return;
        if(!v.getScoreboardTags().contains("prisoneconomy_admin_killable"))return;
        if(e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent hit &&
           hit.getDamager() instanceof Player p && admin(p)) {
            v.setInvulnerable(false);
            e.setCancelled(false);
            return;
        }
        e.setCancelled(true);
    }
    // Paper 1.21.11 no longer exposes a mutable online-player count in ServerListPingEvent.

    private String findOwnedCity(Player player, Location at) {
        ConfigurationSection sec=data.getConfigurationSection("regions");if(sec==null)return null;
        for(String name:sec.getKeys(false)){String path="regions."+name;
            if(!data.getString(path+".type","").equals("city"))continue;
            if(!player.getUniqueId().toString().equals(data.getString(path+".owner")))continue;
            Location[] corners=dataRegion(name);if(corners!=null&&inside(at,corners))return name;
        }return null;
    }
    private Location[] dataRegion(String name) {
        String path="regions."+name;if(!data.contains(path+".world"))return null;
        World world=Bukkit.getWorld(data.getString(path+".world"));if(world==null)return null;
        return new Location[]{new Location(world,data.getInt(path+".x1"),data.getInt(path+".y1"),data.getInt(path+".z1")),
            new Location(world,data.getInt(path+".x2"),data.getInt(path+".y2"),data.getInt(path+".z2"))};
    }
    private Location dealCorner(String path,boolean first) {
        World world=Bukkit.getWorld(data.getString(path+".world"));if(world==null)return null;
        return new Location(world,data.getInt(path+(first?".x1":".x2")),data.getInt(path+(first?".y1":".y2")),data.getInt(path+(first?".z1":".z2")));
    }
    private boolean overlapsExistingPlot(Location one,Location two,String ignoreDeal) {
        int x1=Math.min(one.getBlockX(),two.getBlockX()),x2=Math.max(one.getBlockX(),two.getBlockX());
        int y1=Math.min(one.getBlockY(),two.getBlockY()),y2=Math.max(one.getBlockY(),two.getBlockY());
        int z1=Math.min(one.getBlockZ(),two.getBlockZ()),z2=Math.max(one.getBlockZ(),two.getBlockZ());
        ConfigurationSection regionsSec=data.getConfigurationSection("regions");
        if(regionsSec!=null)for(String name:regionsSec.getKeys(false)){String path="regions."+name;if(!data.getString(path+".type","").equals("house"))continue;
            if(!one.getWorld().getName().equals(data.getString(path+".world")))continue;
            if(x1<=data.getInt(path+".x2")&&x2>=data.getInt(path+".x1")&&y1<=data.getInt(path+".y2")&&y2>=data.getInt(path+".y1")&&z1<=data.getInt(path+".z2")&&z2>=data.getInt(path+".z1"))return true;
        }
        ConfigurationSection dealsSec=data.getConfigurationSection("deals");
        if(dealsSec!=null)for(String id:dealsSec.getKeys(false)){String path="deals."+id;if(id.equals(ignoreDeal)||!data.getString(path+".status","").equals("pending"))continue;
            if(!one.getWorld().getName().equals(data.getString(path+".world")))continue;
            if(x1<=data.getInt(path+".x2")&&x2>=data.getInt(path+".x1")&&y1<=data.getInt(path+".y2")&&y2>=data.getInt(path+".y1")&&z1<=data.getInt(path+".z2")&&z2>=data.getInt(path+".z1"))return true;
        }return false;
    }
    private Location[] shopRegion(String id) {
        String path="shops."+id;World w=Bukkit.getWorld(data.getString(path+".world",""));
        if(w==null||!data.contains(path+".x1"))return null;
        return new Location[]{new Location(w,data.getInt(path+".x1"),data.getInt(path+".y1"),data.getInt(path+".z1")),new Location(w,data.getInt(path+".x2"),data.getInt(path+".y2"),data.getInt(path+".z2"))};
    }
    private boolean boxesOverlap(Location[] a,Location[] b) {
        if(a[0].getWorld()!=b[0].getWorld())return false;
        return a[0].getBlockX()<=b[1].getBlockX()&&a[1].getBlockX()>=b[0].getBlockX()&&a[0].getBlockY()<=b[1].getBlockY()&&a[1].getBlockY()>=b[0].getBlockY()&&a[0].getBlockZ()<=b[1].getBlockZ()&&a[1].getBlockZ()>=b[0].getBlockZ();
    }
    private String shopAt(Location at) {
        ConfigurationSection sec=data.getConfigurationSection("shops");if(sec==null)return null;
        for(String id:sec.getKeys(false)){Location[] b=shopRegion(id);if(b!=null&&inside(at,b))return id;}return null;
    }
    private boolean hasShopAccess(String shop, UUID playerId) {
        String base="shops."+shop;
        String id=playerId.toString();
        if(!data.getStringList(base+".access").contains(id)) return false;
        long expires=data.getLong(base+".accessExpiry."+id,0L);
        if(expires>0L && System.currentTimeMillis()>=expires) {
            List<String> access=new ArrayList<>(data.getStringList(base+".access"));
            access.remove(id);
            data.set(base+".access",access);
            data.set(base+".accessExpiry."+id,null);
            saveData();
            Player online=Bukkit.getPlayer(playerId);
            if(online!=null) msg(online,"Срок доступа к магазину "+shop+" истёк.");
            return false;
        }
        return true;
    }
    private boolean canBuild(Player player,Location at) {
        if(player.isOp()) return true;
        String shop=shopAt(at);
        if(shop!=null)return hasShopAccess(shop,player.getUniqueId());
        ConfigurationSection sec=data.getConfigurationSection("regions");if(sec==null)return true;
        // City and house land is shared: every player may build there.
        // Explicit /create rg protection remains restricted to OPs.
        for(String name:sec.getKeys(false)) {
            String path="regions."+name;
            Location[] corners=dataRegion(name);
            if(corners==null || !inside(at,corners)) continue;
            String type=data.getString(path+".type","region");
            if(type.equals("house") || type.equals("city")) return true;
            if(type.equals("region")) return false;
        }
        return true;
    }
    private void loadRegions() {
        regions.clear(); regionTypes.clear();
        ConfigurationSection sec=data.getConfigurationSection("regions"); if(sec==null)return;
        for(String name:sec.getKeys(false)) {
            String path="regions."+name; World w=Bukkit.getWorld(data.getString(path+".world",""));
            if(w==null)continue;
            Location a=new Location(w,data.getInt(path+".x1"),data.getInt(path+".y1"),data.getInt(path+".z1"));
            Location b=new Location(w,data.getInt(path+".x2"),data.getInt(path+".y2"),data.getInt(path+".z2"));
            regions.put(name,new Location[]{a,b}); regionTypes.put(name,data.getString(path+".type","region"));
        }
    }
    private boolean inside(Location l, Location[] corners) {
        if(l.getWorld()!=corners[0].getWorld())return false;
        return l.getBlockX()>=corners[0].getBlockX()&&l.getBlockX()<=corners[1].getBlockX()
            &&l.getBlockY()>=corners[0].getBlockY()&&l.getBlockY()<=corners[1].getBlockY()
            &&l.getBlockZ()>=corners[0].getBlockZ()&&l.getBlockZ()<=corners[1].getBlockZ();
    }
    private String regionAt(Location l) {
        String best=null;
        long bestVolume=Long.MAX_VALUE;
        for(var entry:regions.entrySet()) {
            Location[] b=entry.getValue();
            if(!inside(l,b)) continue;
            long sx=(long)b[1].getBlockX()-b[0].getBlockX()+1;
            long sy=(long)b[1].getBlockY()-b[0].getBlockY()+1;
            long sz=(long)b[1].getBlockZ()-b[0].getBlockZ()+1;
            long volume=sx*sy*sz;
            if(volume<bestVolume) { best=entry.getKey(); bestVolume=volume; }
        }
        return best;
    }
    private String displayPlayer(String raw) {
        if(raw==null || raw.isBlank()) return "не указан";
        try { return playerName(UUID.fromString(raw)); }
        catch(IllegalArgumentException ex) { return raw; }
    }
    private String regionTypeLabel(String type) {
        return switch(type==null?"region":type.toLowerCase(Locale.ROOT)) {
            case "city" -> "город";
            case "house" -> "дом";
            default -> "приват";
        };
    }
    private void saveLocation(String path, Location l) {
        data.set(path+".world",l.getWorld().getName());data.set(path+".x",l.getX());data.set(path+".y",l.getY());data.set(path+".z",l.getZ());
        data.set(path+".yaw",l.getYaw());data.set(path+".pitch",l.getPitch());saveData();
    }
    private Location readLocation(String path) {
        if(!data.contains(path+".world"))return null;World w=Bukkit.getWorld(data.getString(path+".world"));
        return w==null?null:new Location(w,data.getDouble(path+".x"),data.getDouble(path+".y"),data.getDouble(path+".z"),(float)data.getDouble(path+".yaw"),(float)data.getDouble(path+".pitch"));
    }

    private void giveRegistryBook(Player p) {
        List<String> pages=new ArrayList<>();
        StringBuilder page=new StringBuilder("§lРЕЕСТР PrisonEconomy\n§0Сформировано: "+new Date()+"\n\n");
        int[] counts=new int[4];
        ConfigurationSection loans=data.getConfigurationSection("loans");
        if(loans!=null) for(String id:loans.getKeys(false)) {
            String path=loanPath(id);
            String lender=displayPlayer(data.getString(path+".lender"));
            String borrower=displayPlayer(data.getString(path+".borrower"));
            long accepted=data.getLong(path+".accepted");
            long periods=accepted<=0?0:Math.max(0,(System.currentTimeMillis()-accepted)/Math.max(1,data.getLong(path+".intervalMillis",86400000L)));
            String entry="ДОГОВОР "+data.getString(path+".type","кредит")+"\nКредитор: "+lender+"\nДолжник: "+borrower
                +"\nВыдано: "+data.getInt(path+".amount")+" алм.\nСтавка: "+data.getDouble(path+".percent")+"% каждые "
                +data.getString(path+".intervalLabel","1d")+"\nПериодов: "+periods+"\nК возврату: "+(long)owed(id)
                +" алм.\nСрок: "+(data.getLong(path+".due")<=0?"после принятия":new Date(data.getLong(path+".due")))
                +"\nСтатус: "+status(id)+"\n\n";
            if(page.length()+entry.length()>240) { pages.add(page.toString()); page=new StringBuilder(); }
            page.append(entry); counts[0]++;
        }

        ConfigurationSection businesses=data.getConfigurationSection("businesses");
        if(businesses!=null) for(String id:businesses.getKeys(false)) {
            String path="businesses."+id;
            String fallback;
            try { fallback=playerName(UUID.fromString(id)); } catch(IllegalArgumentException ex) { fallback=id; }
            String entry="РЕЕСТР БИЗНЕСА: "+data.getString(path+".type","ИП")+"\nНазвание: "+data.getString(path+".name","без названия")
                +"\nВладелец: "+data.getString(path+".player",fallback)+"\nКуплено за: "+data.getInt(path+".price",0)
                +" алм.\nЗарегистрировал: "+data.getString(path+".registeredBy","неизвестно")
                +"\nДата: "+new Date(data.getLong(path+".registeredAt"));
            ConfigurationSection franchises=data.getConfigurationSection(path+".franchises");
            if(franchises!=null) for(String fid:franchises.getKeys(false))
                entry+="\nФраншиза: "+data.getString(path+".franchises."+fid+".player",fid)+" — "+data.getInt(path+".franchises."+fid+".price")+" алм.";
            entry+="\n\n";
            if(page.length()+entry.length()>240) { pages.add(page.toString()); page=new StringBuilder(); }
            page.append(entry); counts[1]++;
        }

        ConfigurationSection regionSection=data.getConfigurationSection("regions");
        if(regionSection!=null) for(String name:regionSection.getKeys(false)) {
            String path="regions."+name;
            String type=data.getString(path+".type","region");
            String owner=displayPlayer(data.getString(path+".owner"));
            String creator=displayPlayer(data.getString(path+".createdBy"));
            String city=data.getString(path+".city","");
            String entry="ЗЕМЕЛЬНЫЙ УЧАСТОК: "+name+"\nНазвание: "+data.getString(path+".displayName",name)
                +"\nТип: "+regionTypeLabel(type)+"\nВладелец: "+owner+"\nСоздал: "+creator
                +(city.isBlank()?"":"\nГород: "+data.getString("regions."+city+".displayName",city))
                +"\nМир: "+data.getString(path+".world","неизвестен")+"\nPvP: "+(data.getBoolean(path+".pvp")?"включено":"выключено")
                +"\nКоординаты: X "+data.getInt(path+".x1")+".."+data.getInt(path+".x2")
                +", Y "+data.getInt(path+".y1")+".."+data.getInt(path+".y2")
                +", Z "+data.getInt(path+".z1")+".."+data.getInt(path+".z2")+"\n\n";
            if(page.length()+entry.length()>240) { pages.add(page.toString()); page=new StringBuilder(); }
            page.append(entry); counts[2]++;
        }

        ConfigurationSection shops=data.getConfigurationSection("shops");
        if(shops!=null) for(String id:shops.getKeys(false)) {
            String path="shops."+id;
            String owner=displayPlayer(data.getString(path+".owner"));
            String parent=data.getString(path+".parent","не указан");
            long expiry=0L;
            ConfigurationSection expiries=data.getConfigurationSection(path+".accessExpiry");
            if(expiries!=null) for(String key:expiries.getKeys(false)) expiry=Math.max(expiry,expiries.getLong(key));
            String rent=owner.equals("не указан")?"свободен":(expiry>0&&expiry<=System.currentTimeMillis()?"аренда истекла":"арендован");
            String entry="РЕЕСТР ЛАРЬКА: "+id+"\nСтатус: "+rent+"\nАрендатор: "+owner
                +"\nРегион: "+parent+"\nСоздал: "+displayPlayer(data.getString(path+".createdBy"))
                +"\nМир: "+data.getString(path+".world","неизвестен")
                +"\nКоординаты: X "+data.getInt(path+".x1")+".."+data.getInt(path+".x2")
                +", Y "+data.getInt(path+".y1")+".."+data.getInt(path+".y2")
                +", Z "+data.getInt(path+".z1")+".."+data.getInt(path+".z2")
                +"\nОплата: "+data.getInt(path+".rentPrice",0)+" алм."
                +(expiry>0?"\nДоступ до: "+new Date(expiry):"")+"\n\n";
            if(page.length()+entry.length()>240) { pages.add(page.toString()); page=new StringBuilder(); }
            page.append(entry); counts[3]++;
        }

        if(page.length()>0 || pages.isEmpty()) pages.add(page.toString());
        ItemStack book=new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta=(BookMeta)book.getItemMeta();
        meta.setTitle("Реестр сервера"); meta.setAuthor("PrisonEconomy"); meta.setPages(pages);
        book.setItemMeta(meta);
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(book);
        for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
        msg(p,"Книга реестра выдана. Договоров: "+counts[0]+", бизнесов: "+counts[1]+", участков: "+counts[2]+", ларьков: "+counts[3]+".");
    }

    private void scanLoadedContainers(CommandSender s){
        int found=0;for(World w:Bukkit.getWorlds())for(var chunk:w.getLoadedChunks())for(BlockState state:chunk.getTileEntities()){
            if(state instanceof org.bukkit.block.Container container){int count=0;for(ItemStack item:container.getInventory().getContents())if(item!=null&&item.getType()==Material.DIAMOND)count+=item.getAmount();if(count>0){found++;msg(s,w.getName()+" "+state.getX()+", "+state.getY()+", "+state.getZ()+" — "+count+" алм.");}}
        }msg(s,"Проверка загруженных чанков завершена. Хранилищ найдено: "+found);
    }
    private boolean deny(CommandSender s){msg(s,"Недостаточно прав (требуется OP).");return true;}
    private boolean usage(CommandSender s,String u){msg(s,"Использование: "+u);return true;}

    private int countDiamonds(Inventory inventory) {
        int count=0;
        for(ItemStack item:inventory.getContents()) if(item!=null && item.getType()==Material.DIAMOND) count+=item.getAmount();
        return count;
    }
    private String inventoryLabel(Inventory inventory) {
        return switch(inventory.getType()) {
            case ENDER_CHEST -> "эндер-сундук";
            case CHEST -> "сундук";
            case BARREL -> "бочка";
            case DISPENSER -> "раздатчик";
            case DROPPER -> "выбрасыватель";
            case FURNACE -> "печь";
            case BLAST_FURNACE -> "плавильная печь";
            case SMOKER -> "коптильня";
            case HOPPER -> "воронка";
            case SHULKER_BOX -> " шалкер";
            default -> inventory.getType().name().toLowerCase(Locale.ROOT);
        };
    }
    private void alertDiamondMine(Player miner, Location at) {
        String where=at.getWorld().getName()+" "+at.getBlockX()+", "+at.getBlockY()+", "+at.getBlockZ();
        Component line=Component.text("[Diamond SMP] Игрок "+miner.getName()+" добыл алмазную руду. Координаты: "+where);
        for(Player viewer:Bukkit.getOnlinePlayers()) if(admin(viewer)) viewer.sendMessage(line);
    }
    private void alertDiamondDeposit(Player player, Inventory inventory, int amount) {
        Location at=inventory.getLocation();
        if(at==null) at=player.getLocation();
        String where=at.getWorld().getName()+" "+at.getBlockX()+", "+at.getBlockY()+", "+at.getBlockZ();
        String label=inventory.getType()==InventoryType.ENDER_CHEST?"эндер-сундук":inventoryLabel(inventory);
        String command="/diamondtp "+at.getWorld().getName()+" "+at.getBlockX()+" "+at.getBlockY()+" "+at.getBlockZ();
        Component line=Component.text("[Diamond SMP] "+player.getName()+" положил "+amount+" алм. в "+label+". Координаты: "+where+" ");
        line=line.append(Component.text("[ТП К МЕСТУ]").clickEvent(ClickEvent.runCommand(command)));
        for(Player viewer:Bukkit.getOnlinePlayers()) if(admin(viewer)) viewer.sendMessage(line);
    }
    @EventHandler public void onDiamondOreBreak(org.bukkit.event.block.BlockBreakEvent e) {
        Material type=e.getBlock().getType();
        if(type==Material.DIAMOND_ORE || type==Material.DEEPSLATE_DIAMOND_ORE) alertDiamondMine(e.getPlayer(),e.getBlock().getLocation());
    }
    @EventHandler public void onDiamondInventoryClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player player)) return;
        Inventory top=e.getView().getTopInventory();
        if(top.getType()==InventoryType.CRAFTING || top.getType()==InventoryType.PLAYER) return;
        int before=countDiamonds(top);
        Bukkit.getScheduler().runTask(this,()->{
            if(!player.isOnline()) return;
            int added=countDiamonds(top)-before;
            if(added>0) alertDiamondDeposit(player,top,added);
        });
    }
    @EventHandler public void onDiamondInventoryDrag(InventoryDragEvent e) {
        if(!(e.getWhoClicked() instanceof Player player)) return;
        Inventory top=e.getView().getTopInventory();
        if(top.getType()==InventoryType.CRAFTING || top.getType()==InventoryType.PLAYER) return;
        int before=countDiamonds(top);
        Bukkit.getScheduler().runTask(this,()->{
            if(!player.isOnline()) return;
            int added=countDiamonds(top)-before;
            if(added>0) alertDiamondDeposit(player,top,added);
        });
    }


    private void openKitStartEditor(Player player) {
        Inventory inv=Bukkit.createInventory(null,54,Component.text(KITSTART_TITLE));
        List<?> saved=data.getList("kitstart.items",List.of());
        for(int i=0;i<Math.min(45,saved.size());i++) {
            Object value=saved.get(i);
            if(value instanceof ItemStack item && item.getType()!=Material.AIR) inv.setItem(i,item.clone());
        }
        ItemStack save=new ItemStack(Material.LIME_DYE);
        var meta=save.getItemMeta();
        meta.displayName(Component.text("Сохранить стартовый набор"));
        meta.lore(List.of(Component.text("Игроки, которые впервые зайдут после сохранения,"),
            Component.text("получат предметы из верхних 45 ячеек.")));
        save.setItemMeta(meta);
        inv.setItem(KITSTART_SAVE_SLOT,save);
        ItemStack info=new ItemStack(Material.BOOK);
        var infoMeta=info.getItemMeta();
        infoMeta.displayName(Component.text("Настройка KitStart"));
        infoMeta.lore(List.of(Component.text("Положи нужные предметы в первые 45 ячеек."),
            Component.text("Нажми зелёный краситель для сохранения."),
            Component.text("Закрытие меню без сохранения отменяет изменения.")));
        info.setItemMeta(infoMeta);
        inv.setItem(45,info);
        player.openInventory(inv);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onKitStartEditorClick(InventoryClickEvent e) {
        if(!e.getView().title().equals(Component.text(KITSTART_TITLE))) return;
        int raw=e.getRawSlot();
        if(raw==KITSTART_SAVE_SLOT && e.getClickedInventory()==e.getView().getTopInventory()) {
            e.setCancelled(true);
            List<ItemStack> items=new ArrayList<>();
            Inventory inv=e.getView().getTopInventory();
            for(int i=0;i<45;i++) {
                ItemStack item=inv.getItem(i);
                items.add(item==null||item.getType()==Material.AIR?null:item.clone());
            }
            data.set("kitstart.items",items);
            saveData();
            msg(e.getWhoClicked(),"Стартовый набор сохранён. Новые игроки будут получать его один раз.");
            e.getWhoClicked().closeInventory();
            return;
        }
        if(raw>=45 && raw<54) e.setCancelled(true);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onKitStartEditorDrag(InventoryDragEvent e) {
        if(!e.getView().title().equals(Component.text(KITSTART_TITLE))) return;
        for(int raw:e.getRawSlots()) if(raw>=45) { e.setCancelled(true); return; }
    }


    private ItemStack customFood(Material material, String name, NamespacedKey model, NamespacedKey marker) {
        ItemStack item = new ItemStack(material);
        var meta = item.getItemMeta();
        meta.displayName(Component.text(name, net.kyori.adventure.text.format.NamedTextColor.GREEN));
        meta.setItemModel(model);
        meta.getPersistentDataContainer().set(marker, org.bukkit.persistence.PersistentDataType.BYTE, (byte)1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack lettuceSeeds(int amount) {
        ItemStack item = customFood(Material.WHEAT_SEEDS, "Семена салата",
            new NamespacedKey("prisoneconomy","lettuce_seeds"), lettuceSeedKey);
        item.setAmount(amount); return item;
    }
    private ItemStack lettuce(int amount) {
        ItemStack item = customFood(Material.GREEN_DYE, "Свежий салат",
            new NamespacedKey("prisoneconomy","lettuce"), lettuceKey);
        item.setAmount(amount); return item;
    }
    private ItemStack sauce(int amount) {
        ItemStack item = customFood(Material.COOKIE, "Соус",
            new NamespacedKey("prisoneconomy","burger_sauce"), sauceKey);
        item.setAmount(amount); return item;
    }
    private ItemStack rawBun(int amount) {
        ItemStack item = customFood(Material.WHEAT, "Сырая булочка",
            new NamespacedKey("prisoneconomy","raw_bun"), rawBunKey);
        item.setAmount(amount); return item;
    }
    private ItemStack toastedBun(int amount) {
        ItemStack item = customFood(Material.BREAD, "Поджаренная булочка",
            new NamespacedKey("prisoneconomy","toasted_bun"), toastedBunKey);
        item.setAmount(amount); return item;
    }

    private void registerBurgerRecipes() {
        ShapelessRecipe oilRecipe=new ShapelessRecipe(new NamespacedKey("prisoneconomy","sunflower_oil_recipe"),oil(1)); oilRecipe.addIngredient(2,Material.WHEAT_SEEDS); Bukkit.addRecipe(oilRecipe);
        ShapelessRecipe slicesRecipe=new ShapelessRecipe(new NamespacedKey("prisoneconomy","potato_slices_recipe"),slices(3)); slicesRecipe.addIngredient(Material.POTATO); Bukkit.addRecipe(slicesRecipe);
        // Fries are prepared only through the café kitchen GUI; no vanilla furnace recipe is registered.
        NamespacedKey seedRecipe = new NamespacedKey("prisoneconomy", "lettuce_seed_recipe");
        ShapelessRecipe seeds = new ShapelessRecipe(seedRecipe, lettuceSeeds(1));
        seeds.addIngredient(4, Material.WHEAT_SEEDS);
        Bukkit.addRecipe(seeds);

        NamespacedKey sauceRecipe = new NamespacedKey("prisoneconomy", "burger_sauce_recipe");
        ShapelessRecipe sauceCraft = new ShapelessRecipe(sauceRecipe, sauce(1));
        sauceCraft.addIngredient(2, Material.EGG);
        Bukkit.addRecipe(sauceCraft);

        NamespacedKey rawBunRecipe = new NamespacedKey("prisoneconomy", "raw_bun_recipe");
        ShapelessRecipe buns = new ShapelessRecipe(rawBunRecipe, rawBun(2));
        buns.addIngredient(Material.BREAD);
        Bukkit.addRecipe(buns);

        NamespacedKey burgerRecipe = new NamespacedKey("prisoneconomy", "ordinary_chicken_burger_recipe");
        Bukkit.removeRecipe(burgerRecipe);

        NamespacedKey cookKey = new NamespacedKey("prisoneconomy", "toast_bun");
        FurnaceRecipe cook = new FurnaceRecipe(cookKey, toastedBun(1),
            new RecipeChoice.ExactChoice(rawBun(1)), 0.1f, 200);
        Bukkit.addRecipe(cook);
    }

        private ItemStack customFood(Material mat,int n,String name,NamespacedKey key,String model){ItemStack i=new ItemStack(mat,n);var m=i.getItemMeta();m.displayName(Component.text(name));m.setItemModel(new NamespacedKey("prisoneconomy",model));m.getPersistentDataContainer().set(key,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);i.setItemMeta(m);return i;}
    private ItemStack oil(int n){return customFood(Material.BLAZE_POWDER,n,"Подсолнечное масло",oilKey,"sunflower_oil");}
    private ItemStack slices(int n){return customFood(Material.POTATO,n,"Картофельные дольки",slicesKey,"potato_slices");}
    private ItemStack fries(int n){return customFood(Material.BAKED_POTATO,n,"Картошка фри",friesKey,"fries");}
    private boolean isFries(ItemStack i){return i!=null&&i.hasItemMeta()&&i.getItemMeta().getPersistentDataContainer().has(friesKey,org.bukkit.persistence.PersistentDataType.BYTE);}
    private void giveFryer(Player p){String id=cafeAt(p.getLocation());if(id==null||!cafeOwner(id,p)){msg(p,"Фритюрницу можно получить только внутри своего кафе.");return;}ItemStack i=new ItemStack(Material.FURNACE);var m=i.getItemMeta();m.displayName(Component.text("Фритюрница кафе"));m.getPersistentDataContainer().set(fryerKey,org.bukkit.persistence.PersistentDataType.STRING,id);i.setItemMeta(m);giveCafeItem(p,i);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void placeFryer(org.bukkit.event.block.BlockPlaceEvent e){ItemStack i=e.getItemInHand();if(i==null||!i.hasItemMeta())return;String id=i.getItemMeta().getPersistentDataContainer().get(fryerKey,org.bukkit.persistence.PersistentDataType.STRING);if(id==null)return;if(!cafeOwner(id,e.getPlayer())||!id.equals(cafeAt(e.getBlockPlaced().getLocation()))){e.setCancelled(true);msg(e.getPlayer(),"Фритюрницу можно ставить только в своём кафе.");return;}if(e.getBlockPlaced().getState() instanceof org.bukkit.block.TileState t){t.getPersistentDataContainer().set(fryerKey,org.bukkit.persistence.PersistentDataType.STRING,id);t.update();}}
    // Prevent custom sunflower oil (BLAZE_ROD base item) from being converted into blaze powder.
    @EventHandler(priority=EventPriority.HIGHEST)
    public void blockOilBlazePowderCraft(org.bukkit.event.inventory.PrepareItemCraftEvent e){
        ItemStack result=e.getInventory().getResult();
        if(result==null||result.getType()!=Material.BLAZE_POWDER)return;
        for(ItemStack ingredient:e.getInventory().getMatrix()){
            if(isOil(ingredient)){e.getInventory().setResult(null);return;}
        }
    }

    private boolean isCafeFryerInventory(org.bukkit.inventory.Inventory inventory){
        if(inventory==null||inventory.getLocation()==null)return false;
        if(!(inventory.getLocation().getBlock().getState() instanceof org.bukkit.block.TileState tile))return false;
        return tile.getPersistentDataContainer().has(fryerKey,org.bukkit.persistence.PersistentDataType.STRING);
    }

    // Explicitly permit oil in the fuel slot of the tagged café fryer only.
    @EventHandler(priority=EventPriority.HIGHEST)
    public void cafeFryerFuelSlot(org.bukkit.event.inventory.InventoryClickEvent e){
        org.bukkit.inventory.Inventory top=e.getView().getTopInventory();
        if(top.getType()!=org.bukkit.event.inventory.InventoryType.FURNACE||!isCafeFryerInventory(top))return;
        ItemStack cursor=e.getCursor();
        ItemStack current=e.getCurrentItem();
        boolean cursorEmpty=cursor==null||cursor.getType().isAir();
        boolean currentEmpty=current==null||current.getType().isAir();
        if(e.getRawSlot()==1){
            // Oil may be inserted, but never removed from the fryer.
            if(!cursorEmpty&&isOil(cursor)&&currentEmpty){e.setCancelled(false);return;}
            if(!cursorEmpty&&isOil(cursor)&&!currentEmpty&&isOil(current)){e.setCancelled(false);return;}
            e.setCancelled(true);
        }else if(e.isShiftClick()&&e.getRawSlot()>=top.getSize()){
            // Let only oil shift-click into the fuel slot.
            if(isOil(current))e.setCancelled(false);
        }else if(e.isShiftClick()&&e.getRawSlot()==1&&isOil(current)){
            e.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void cafeFryerFuelDrag(org.bukkit.event.inventory.InventoryDragEvent e){
        org.bukkit.inventory.Inventory top=e.getView().getTopInventory();
        if(top.getType()!=org.bukkit.event.inventory.InventoryType.FURNACE||!isCafeFryerInventory(top))return;
        if(e.getRawSlots().contains(1)){
            // Dragging oil into the slot is allowed; dragging anything else or taking it out is blocked.
            if(!isOil(e.getOldCursor()))e.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void cafeFryerFuel(org.bukkit.event.inventory.FurnaceBurnEvent e){
        if(!(e.getBlock().getState() instanceof org.bukkit.block.TileState tile))return;
        boolean isFryer=tile.getPersistentDataContainer().has(fryerKey,org.bukkit.persistence.PersistentDataType.STRING);
        // Sunflower oil is reserved for the café fryer; it must not work in an ordinary furnace.
        if(!isFryer){if(isOil(e.getFuel()))e.setCancelled(true);return;}
        if(!isOil(e.getFuel())){e.setCancelled(true);return;}
        // Expand each oil bottle into three short fuel units. Vanilla consumes
        // one unit per 160-tick fry, so the visible oil stack reaches zero only
        // after three completed cooking cycles.
        if(e.getBlock().getState() instanceof org.bukkit.block.Furnace furnace){
            ItemStack fuel=furnace.getInventory().getFuel();
            if(isOil(fuel)){
                byte state=fuel.getItemMeta().getPersistentDataContainer().getOrDefault(oilKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);
                if(state==1){
                    int amount=fuel.getAmount();
                    fuel.setAmount(Math.min(64,amount*3));
                    var meta=fuel.getItemMeta();
                    meta.getPersistentDataContainer().set(oilKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)2);
                    fuel.setItemMeta(meta);
                    furnace.getInventory().setFuel(fuel);
                }
            }
        }
        e.setBurnTime(160);
        e.setBurning(true);
    }
    private boolean isOil(ItemStack i){return i!=null&&i.hasItemMeta()&&i.getItemMeta().getPersistentDataContainer().has(oilKey,org.bukkit.persistence.PersistentDataType.BYTE);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void cafeFryerSmelt(org.bukkit.event.inventory.FurnaceSmeltEvent e){
        ItemStack src=e.getSource();
        boolean isSlices=src!=null&&src.hasItemMeta()
            &&src.getItemMeta().getPersistentDataContainer().has(slicesKey,org.bukkit.persistence.PersistentDataType.BYTE);
        boolean isFryResult=isFries(e.getResult());
        if(!(e.getBlock().getState() instanceof org.bukkit.block.TileState tile)
            || !tile.getPersistentDataContainer().has(fryerKey,org.bukkit.persistence.PersistentDataType.STRING)) {
            // Do not interfere with ordinary furnace recipes; block only the custom fries recipe.
            if(isSlices||isFryResult)e.setCancelled(true);
            return;
        }
        String cafeId=tile.getPersistentDataContainer().get(fryerKey,org.bukkit.persistence.PersistentDataType.STRING);
        String currentCafe=cafeAt(e.getBlock().getLocation());
        if(cafeId==null||!cafeId.equals(currentCafe)||!isSlices){
            e.setCancelled(true);
            return;
        }
        e.setResult(fries(1));
    }
    private String cropId(Location location) {
        return location.getWorld().getName()+":"+location.getBlockX()+":"+location.getBlockY()+":"+location.getBlockZ();
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onPlantLettuce(PlayerInteractEvent event) {
        if(event.getAction()!=Action.RIGHT_CLICK_BLOCK || event.getClickedBlock()==null) return;
        ItemStack held=event.getItem();
        if(held==null || !held.hasItemMeta()
            || !held.getItemMeta().getPersistentDataContainer().has(lettuceSeedKey, org.bukkit.persistence.PersistentDataType.BYTE)) return;
        Block soil=event.getClickedBlock();
        if(soil.getType()!=Material.FARMLAND || soil.getRelative(0,1,0).getType()!=Material.AIR) return;
        event.setCancelled(true);
        Block crop=soil.getRelative(0,1,0);
        crop.setType(Material.CARROTS);
        org.bukkit.block.data.Ageable cropData=(org.bukkit.block.data.Ageable)crop.getBlockData();
        cropData.setAge(0);
        crop.setBlockData(cropData);
        lettuceCrops.add(cropId(crop.getLocation()));
        if(held.getAmount()==1) event.getPlayer().getInventory().setItem(event.getHand(), null);
        else held.setAmount(held.getAmount()-1);
        event.getPlayer().sendMessage(ChatColor.GREEN+"Ты посадил салат.");
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onHarvestLettuce(org.bukkit.event.block.BlockBreakEvent event) {
        Block block=event.getBlock();
        String id=cropId(block.getLocation());
        if(!lettuceCrops.contains(id)) return;
        org.bukkit.block.data.BlockData cropData=block.getBlockData();
        boolean mature=cropData instanceof org.bukkit.block.data.Ageable ageable
            && ageable.getAge()>=ageable.getMaximumAge();
        lettuceCrops.remove(id);
        event.setDropItems(false);
        if(mature) {
            block.getWorld().dropItemNaturally(block.getLocation(), lettuce(2));
            block.getWorld().dropItemNaturally(block.getLocation(), lettuceSeeds(3));
        } else {
            block.getWorld().dropItemNaturally(block.getLocation(), lettuceSeeds(1));
        }
        saveData();
    }

    @EventHandler
    public void hideBurgerRecipes(org.bukkit.event.player.PlayerRecipeDiscoverEvent event) {
        String key=event.getRecipe().toString();
        if(key.endsWith(":lettuce_seed_recipe") || key.endsWith(":burger_sauce_recipe")
            || key.endsWith(":raw_bun_recipe") || key.endsWith(":ordinary_chicken_burger_recipe")
            || key.endsWith(":toast_bun") || key.endsWith(":sunflower_oil_recipe") || key.endsWith(":potato_slices_recipe") || key.endsWith(":cafe_fries_recipe")) event.setCancelled(true);
    }

    private ItemStack createChickenBurger(int amount) {
        ItemStack burger=new ItemStack(Material.COOKED_CHICKEN,amount);
        var meta=burger.getItemMeta();
        meta.displayName(Component.text("Чикенбургер", net.kyori.adventure.text.format.NamedTextColor.GOLD));
        meta.lore(List.of(
            Component.text("Легендарная еда сервера", net.kyori.adventure.text.format.NamedTextColor.GRAY),
            Component.text("Сила C — 2 минуты 30 секунд", net.kyori.adventure.text.format.NamedTextColor.RED),
            Component.text("Скорость V — 2 минуты 30 секунд", net.kyori.adventure.text.format.NamedTextColor.AQUA),
            Component.text("ПКМ — съесть", net.kyori.adventure.text.format.NamedTextColor.YELLOW)
        ));
        meta.setItemModel(new NamespacedKey("prisoneconomy","chicken_burger"));
        meta.getPersistentDataContainer().set(chickenBurgerKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);
        burger.setItemMeta(meta);
        return burger;
    }

    private ItemStack createOrdinaryChickenBurger(int amount) {
        ItemStack burger=new ItemStack(Material.COOKED_CHICKEN,amount);
        var meta=burger.getItemMeta();
        meta.displayName(Component.text("Обычный Чикенбургер", net.kyori.adventure.text.format.NamedTextColor.GOLD));
        meta.lore(List.of(
            Component.text("Восстанавливает половину голода и насыщения", net.kyori.adventure.text.format.NamedTextColor.GREEN),
            Component.text("Без эффектов", net.kyori.adventure.text.format.NamedTextColor.GRAY)
        ));
        meta.setItemModel(new NamespacedKey("prisoneconomy","chicken_burger"));
        meta.getPersistentDataContainer().set(ordinaryChickenBurgerKey,org.bukkit.persistence.PersistentDataType.BYTE,(byte)1);
        burger.setItemMeta(meta);
        return burger;
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onChickenBurgerConsume(org.bukkit.event.player.PlayerItemConsumeEvent e) {
        ItemStack consumed=e.getItem();
        if(consumed==null || !consumed.hasItemMeta()) return;
        var pdc=consumed.getItemMeta().getPersistentDataContainer();
        Player player=e.getPlayer();
        if(pdc.has(chickenBurgerKey,org.bukkit.persistence.PersistentDataType.BYTE)) {
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION,140,0,false,true,true));
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.STRENGTH,3000,99,false,true,true));
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED,3000,4,false,true,true));
            player.getWorld().playSound(player.getLocation(),Sound.ENTITY_PLAYER_BURP,1f,1f);
            msg(player,"Чикенбургер съеден: Сила 100 и Скорость V на 2:30.");
            return;
        }
        if(pdc.has(ordinaryChickenBurgerKey,org.bukkit.persistence.PersistentDataType.BYTE)) {
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION,140,0,false,true,true));
            player.setFoodLevel(Math.min(20,player.getFoodLevel()+10));
            player.setSaturation(Math.min(20.0f,player.getSaturation()+10.0f));
            player.getWorld().playSound(player.getLocation(),Sound.ENTITY_PLAYER_BURP,1f,1f);
            msg(player,"Обычный Чикенбургер съеден: восстановлена половина голода и насыщения.");
            return;
        }
        if(isFries(consumed)) {
            int foodBefore=player.getFoodLevel();
            float saturationBefore=player.getSaturation();
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION,140,0,false,true,true));
            Bukkit.getScheduler().runTask(this,()->{
                player.setFoodLevel(Math.min(20,foodBefore+3));
                player.setSaturation(Math.min(20.0f,saturationBefore+3.0f));
            });
            player.getWorld().playSound(player.getLocation(),Sound.ENTITY_PLAYER_BURP,1f,1f);
            msg(player,"Картошка фри съедена: +3 голода, +3 насыщения и регенерация на 7 секунд.");
        }
    }

    private void giveKitStart(Player player) {
        String receivedPath="kitstart.received."+player.getUniqueId();
        if(data.getBoolean(receivedPath)) return;
        List<?> saved=data.getList("kitstart.items",List.of());
        List<ItemStack> kit=new ArrayList<>();
        for(Object value:saved) if(value instanceof ItemStack item && item.getType()!=Material.AIR) kit.add(item.clone());
        if(kit.isEmpty()) return;
        for(ItemStack item:kit) {
            Map<Integer,ItemStack> overflow=player.getInventory().addItem(item);
            for(ItemStack extra:overflow.values()) player.getWorld().dropItemNaturally(player.getLocation(),extra);
        }
        data.set(receivedPath,true);
        saveData();
        msg(player,"Ты получил стартовый набор сервера!");
    }

    @EventHandler public void onJoin(PlayerJoinEvent e){
        Player p=e.getPlayer();lastLocations.put(p.getUniqueId(),p.getLocation().clone());
        ConfigurationSection cafes=data.getConfigurationSection("cafes");if(cafes!=null)for(String id:cafes.getKeys(false)){String pending="cafes."+id+".sellerPaymentPending";int amount=data.getInt(pending,0);if(amount>0&&p.getUniqueId().toString().equals(data.getString("cafes."+id+".lastSeller",""))){giveDiamonds(p,amount);data.set(pending,0);saveData();}}
        if(jailed.contains(p.getUniqueId()))p.setGameMode(GameMode.ADVENTURE);
        if(!p.hasPlayedBefore()){Location spawn=readLocation("spawn");if(spawn!=null)Bukkit.getScheduler().runTask(this,()->p.teleport(spawn)); Bukkit.getScheduler().runTask(this,()->giveKitStart(p));}
    }
    @EventHandler public void onQuit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();bhopEnabled.remove(id);bhopWasGrounded.remove(id);lastLocations.put(id,e.getPlayer().getLocation().clone());saveData();}

    @EventHandler public void onMove(PlayerMoveEvent e){
        if(e.getTo()==null)return;
        Player player=e.getPlayer();
        UUID id=player.getUniqueId();
        lastLocations.put(id,e.getTo().clone());
        if(!bhopEnabled.contains(id) || !admin(player))return;
        boolean grounded=player.isOnGround();
        boolean wasGrounded=bhopWasGrounded.getOrDefault(id,grounded);
        bhopWasGrounded.put(id,grounded);
        if(wasGrounded && !grounded && player.getVelocity().getY()>0.1) {
            org.bukkit.util.Vector velocity=player.getVelocity();
            org.bukkit.util.Vector horizontal=new org.bukkit.util.Vector(velocity.getX(),0,velocity.getZ());
            org.bukkit.util.Vector direction;
            if(horizontal.lengthSquared()<0.0025) {
                direction=player.getLocation().getDirection().setY(0);
                if(direction.lengthSquared()<0.0025)return;
                direction.normalize();
            } else direction=horizontal.clone().normalize();
            double boostedSpeed=Math.min(2.35,Math.max(0.48,horizontal.length()*1.28+0.10));
            velocity.setX(direction.getX()*boostedSpeed);
            velocity.setZ(direction.getZ()*boostedSpeed);
            player.setVelocity(velocity);
        }
    }
    @EventHandler public void onChat(AsyncPlayerChatEvent e){if(jailed.contains(e.getPlayer().getUniqueId())){e.setCancelled(true);e.getPlayer().sendMessage("Чат заблокирован в тюрьме.");}}
    @EventHandler public void onCommand(PlayerCommandPreprocessEvent e){if(jailed.contains(e.getPlayer().getUniqueId())&&!e.getPlayer().isOp()){e.setCancelled(true);e.getPlayer().sendMessage("Команды заблокированы в тюрьме.");}}
    // Protect sign interaction and editing inside private regions.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onProtectedSignInteract(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK || e.getClickedBlock()==null)return;
        if(!(e.getClickedBlock().getState() instanceof org.bukkit.block.Sign))return;
        if(!canBuild(e.getPlayer(),e.getClickedBlock().getLocation())) {
            e.setCancelled(true);
            msg(e.getPlayer(),"Нельзя взаимодействовать с табличками в чужом привате.");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onProtectedSignChange(org.bukkit.event.block.SignChangeEvent e) {
        if(!canBuild(e.getPlayer(),e.getBlock().getLocation())) {
            e.setCancelled(true);
            msg(e.getPlayer(),"Нельзя редактировать таблички в чужом привате.");
        }
    }
    // Prevent players from placing or collecting water/lava with buckets in protected regions.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onProtectedBucketEmpty(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        Location target=e.getBlockClicked().getRelative(e.getBlockFace()).getLocation();
        if(!canBuild(e.getPlayer(),target)) {
            e.setCancelled(true);
            msg(e.getPlayer(),"Нельзя разливать воду или лаву в чужом привате.");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onProtectedBucketFill(org.bukkit.event.player.PlayerBucketFillEvent e) {
        if(!canBuild(e.getPlayer(),e.getBlockClicked().getLocation())) {
            e.setCancelled(true);
            msg(e.getPlayer(),"Нельзя забирать жидкости в чужом привате.");
        }
    }
    // Stop liquid from flowing either out of or into a protected region.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onProtectedLiquidFlow(org.bukkit.event.block.BlockFromToEvent e) {
        if(!canBuildForLocation(e.getBlock().getLocation()) || !canBuildForLocation(e.getToBlock().getLocation())) {
            e.setCancelled(true);
        }
    }
    private boolean canBuildForLocation(Location at) {
        ConfigurationSection sec=data.getConfigurationSection("regions");
        if(sec==null)return true;
        for(String name:sec.getKeys(false)) {
            String path="regions."+name;
            Location[] corners=dataRegion(name);
            if(corners==null || !inside(at,corners))continue;
            String type=data.getString(path+".type","region");
            if(type.equals("region"))return false;
        }
        return true;
    }
    @EventHandler public void onBlockPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        if(!canBuild(e.getPlayer(),e.getBlock().getLocation())){e.setCancelled(true);msg(e.getPlayer(),"Здесь нельзя строить: участок принадлежит другому игроку.");}
    }
    @EventHandler public void onBlockBreak(org.bukkit.event.block.BlockBreakEvent e) {
        Player breaker=e.getPlayer();
        Location broken=e.getBlock().getLocation();
        if(!canBuild(breaker,broken)){e.setCancelled(true);msg(breaker,"Здесь нельзя ломать блоки: это закрытый приват.");return;}
        ConfigurationSection sec=data.getConfigurationSection("regions");
        if(sec==null)return;
        for(String name:sec.getKeys(false)) {
            String path="regions."+name;
            String type=data.getString(path+".type","");
            if(!type.equals("city") && !type.equals("house"))continue;
            Location[] corners=dataRegion(name);
            if(corners==null || !inside(broken,corners))continue;
            String owner=data.getString(path+".owner","");
            if(owner.isEmpty() || owner.equals(breaker.getUniqueId().toString()))continue;
            Player ownerPlayer=Bukkit.getPlayer(UUID.fromString(owner));
            if(ownerPlayer!=null) {
                ownerPlayer.sendMessage(ChatColor.GOLD+"[Diamond SMP] "+ChatColor.YELLOW+breaker.getName()
                    +ChatColor.GRAY+" сломал блок в "+(type.equals("city")?"вашем городе ":"вашем доме ")
                    +ChatColor.WHITE+name+ChatColor.GRAY+" ("
                    +broken.getBlockX()+", "+broken.getBlockY()+", "+broken.getBlockZ()+").");
            }
        }
    }
    @EventHandler public void onHouseCityContainerOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player opener)) return;
        Inventory inventory=e.getInventory();
        InventoryType type=inventory.getType();
        if(type!=InventoryType.CHEST && type!=InventoryType.BARREL) return;
        Location at=inventory.getLocation();
        if(at==null) return;
        String region=regionAt(at);
        if(region==null) return;
        String path="regions."+region;
        String regionType=data.getString(path+".type","");
        if(!regionType.equals("house") && !regionType.equals("city")) return;
        String ownerText=data.getString(path+".owner","");
        if(ownerText.isEmpty()) return;
        UUID ownerId;
        try { ownerId=UUID.fromString(ownerText); } catch(IllegalArgumentException ex) { return; }
        if(ownerId.equals(opener.getUniqueId())) return;
        Player owner=Bukkit.getPlayer(ownerId);
        if(owner==null || !owner.isOnline()) return;
        String label=type==InventoryType.BARREL?"бочку":"сундук";
        owner.sendMessage(ChatColor.GOLD+"[Diamond SMP] "+ChatColor.YELLOW+opener.getName()
            +ChatColor.GRAY+" открыл "+label+" в вашем "+(regionType.equals("city")?"городе ":"доме ")
            +ChatColor.WHITE+data.getString(path+".displayName",region)+ChatColor.GRAY+" ("
            +at.getBlockX()+", "+at.getBlockY()+", "+at.getBlockZ()+").");
    }

    @EventHandler public void onProtectedInteract(PlayerInteractEvent e) {
        if(e.getClickedBlock()==null)return;
        Material type=e.getClickedBlock().getType();
        if(type!=Material.CHEST && type!=Material.TRAPPED_CHEST && type!=Material.BARREL)return;
        Player player=e.getPlayer();
        if(player.isOp())return;
        String shop=shopAt(e.getClickedBlock().getLocation());
        if(shop!=null&&!hasShopAccess(shop,player.getUniqueId())){
            e.setCancelled(true);msg(player,"Нет доступа к контейнерам магазина "+shop+".");return;
        }
        String region=regionAt(e.getClickedBlock().getLocation());
        if(region==null)return;
        String path="regions."+region;
        String owner=data.getString(path+".owner","");
        String uuid=player.getUniqueId().toString();
        List<String> access=data.getStringList(path+".containerAccess");
        if(uuid.equals(owner)||access.contains(uuid))return;
        e.setCancelled(true);
        msg(player,"Нет доступа к сундукам и бочкам этого привата.");
    }
    @EventHandler public void onPvp(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if(!(e.getEntity() instanceof Player victim))return;
        Player attacker=null;
        if(e.getDamager() instanceof Player p)attacker=p;
        else if(e.getDamager() instanceof org.bukkit.entity.Projectile projectile && projectile.getShooter() instanceof Player p)attacker=p;
        if(attacker==null)return;
        String region=regionAt(victim.getLocation());
        if(region!=null&&!data.getBoolean("regions."+region+".pvp",false))e.setCancelled(true);
    }
    // Temporarily clear invisible LIGHT blocks around any sapling while vanilla grows the tree.
    // Restore only positions not occupied by the generated tree.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSaplingBonemeal(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        Block sapling=e.getClickedBlock();
        if(sapling==null || !Tag.SAPLINGS.isTagged(sapling.getType())) return;
        ItemStack held=e.getItem();
        if(held==null || held.getType()!=Material.BONE_MEAL) return;

        List<BlockState> removedLights=new ArrayList<>();
        Location base=sapling.getLocation();
        for(int dx=-5;dx<=5;dx++) {
            for(int dz=-5;dz<=5;dz++) {
                for(int dy=1;dy<=16;dy++) {
                    Block target=base.clone().add(dx,dy,dz).getBlock();
                    if(target.getType()!=Material.LIGHT) continue;
                    removedLights.add(target.getState());
                    target.setType(Material.AIR,false);
                }
            }
        }
        if(removedLights.isEmpty()) return;
        Bukkit.getScheduler().runTask(this,()->{
            for(BlockState oldLight:removedLights) {
                Block current=oldLight.getBlock();
                if(current.getType()==Material.AIR) oldLight.update(true,false);
            }
        });
    }

    @EventHandler
    public void onRegistryStickUse(PlayerInteractEvent e) {
        ItemStack held=e.getItem();
        if(held==null || held.getType()!=Material.STICK || !held.hasItemMeta()) return;
        String display=held.getItemMeta().getDisplayName();
        if(! (ChatColor.GOLD+"Проверка реестра земель").equals(display)) return;
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK && e.getAction()!=Action.RIGHT_CLICK_AIR) return;
        e.setCancelled(true);
        Location check=e.getClickedBlock()==null?e.getPlayer().getLocation():e.getClickedBlock().getLocation();
        Player player=e.getPlayer();
        String shop=shopAt(check);
        String region=regionAt(check);
        if(region==null && shop==null) {
            msg(player,"Проверка реестра: здесь нет зарегистрированного участка или ларька.");
            return;
        }
        if(region!=null) {
            String path="regions."+region;
            String type=data.getString(path+".type","region");
            msg(player,"Участок: "+data.getString(path+".displayName",region)+" [ID: "+region+"]");
            msg(player,"Тип: "+regionTypeLabel(type)+" | владелец: "+displayPlayer(data.getString(path+".owner"))
                +" | создал: "+displayPlayer(data.getString(path+".createdBy")));
            String city=data.getString(path+".city","");
            if(!city.isBlank()) msg(player,"Город: "+data.getString("regions."+city+".displayName",city));
            msg(player,"Мир: "+data.getString(path+".world","неизвестен")+" | PvP: "+(data.getBoolean(path+".pvp")?"включено":"выключено"));
            msg(player,"Границы: X "+data.getInt(path+".x1")+".."+data.getInt(path+".x2")
                +", Y "+data.getInt(path+".y1")+".."+data.getInt(path+".y2")
                +", Z "+data.getInt(path+".z1")+".."+data.getInt(path+".z2"));
        }
        if(shop!=null) {
            String path="shops."+shop;
            String owner=displayPlayer(data.getString(path+".owner"));
            long expiry=0L;
            ConfigurationSection expiries=data.getConfigurationSection(path+".accessExpiry");
            if(expiries!=null) for(String key:expiries.getKeys(false)) expiry=Math.max(expiry,expiries.getLong(key));
            String status=owner.equals("не указан")?"свободен":(expiry>0&&expiry<=System.currentTimeMillis()?"срок аренды истёк":"арендован");
            msg(player,"Ларёк: "+shop+" | "+status+" | арендатор: "+owner);
            msg(player,"Родительский регион: "+data.getString(path+".parent","не указан")
                +" | создан: "+displayPlayer(data.getString(path+".createdBy")));
            msg(player,"Оплата: "+data.getInt(path+".rentPrice",0)+" алм."
                +(expiry>0?" | до "+new Date(expiry):""));
        }
    }
}
