package ru.prisoneconomy;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class PrisonEconomy extends JavaPlugin implements Listener, CommandExecutor {
    private YamlConfiguration data;
    private File dataFile;
    private final Map<UUID, Location> lastLocations = new HashMap<>();
    private final Set<UUID> jailed = new HashSet<>();
    private final Map<UUID, UUID> pendingOffer = new HashMap<>();
    private final Map<UUID, Location> pos1 = new HashMap<>(), pos2 = new HashMap<>();
    private final Set<UUID> creditors = new HashSet<>();

    @Override public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        if (!new File(getDataFolder(), "config.yml").exists()) {
            getConfig().set("tax.rate", 0.0);
            saveConfig();
        } else {
            reloadConfig();
        }
        dataFile = new File(getDataFolder(), "registry.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        for (String id : data.getStringList("creditors")) try { creditors.add(UUID.fromString(id)); } catch (Exception ignored) {}
        for (String id : data.getStringList("jailed")) try { jailed.add(UUID.fromString(id)); } catch (Exception ignored) {}
        for (Player p : Bukkit.getOnlinePlayers()) lastLocations.put(p.getUniqueId(), p.getLocation().clone());
        for (String cmd : List.of("kreditor","credit","ipotec","принять","отклонить","погасить","гдедолжник","реестркнига","taxrate","tax","paytax","jail","unjail","палка","pos1","pos2","create","diamondlist","ipoooreg")) {
            PluginCommand c = getCommand(cmd);
            if (c != null) c.setExecutor(this);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("PrisonEconomy enabled.");
    }

    @Override public void onDisable() { saveData(); }

    private void saveData() {
        data.set("creditors", creditors.stream().map(UUID::toString).toList());
        data.set("jailed", jailed.stream().map(UUID::toString).toList());
        for (var e : lastLocations.entrySet()) data.set("last-locations."+e.getKey(), locString(e.getValue()));
        try { data.save(dataFile); } catch (IOException ex) { getLogger().severe("Could not save registry.yml: "+ex.getMessage()); }
    }
    private boolean admin(CommandSender s) { return s.isOp() || s.hasPermission("prisoneconomy.admin"); }
    private void msg(CommandSender s, String m) { s.sendMessage(ChatColor.GOLD+"[PrisonEconomy] "+ChatColor.RESET+m); }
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
        if(cmd.equals("credit")||cmd.equals("ipotec")){if(!(s instanceof Player p)){msg(s,"Только игрок.");return true;}offer(p,a,cmd);return true;}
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
        if(cmd.equals("unjail")){if(!admin(s))return deny(s);if(a.length!=1)return usage(s,"/unjail <игрок>");Player t=Bukkit.getPlayerExact(a[0]);if(t!=null){jailed.remove(t.getUniqueId());t.sendMessage("Вы освобождены.");saveData();}return true;}
        if(cmd.equals("палка")){if(s instanceof Player p){ItemStack stick=new ItemStack(Material.STICK);var meta=stick.getItemMeta();meta.setDisplayName(ChatColor.GOLD+"Проверка реестра земель");meta.setLore(List.of("Специальный инструмент реестра"));stick.setItemMeta(meta);p.getInventory().addItem(stick);msg(p,"Палка выдана.");}return true;}
        if(cmd.equals("pos1")||cmd.equals("pos2")){if(!admin(s))return deny(s);if(!(s instanceof Player p))return true;(cmd.equals("pos1")?pos1:pos2).put(p.getUniqueId(),p.getLocation().getBlock().getLocation());msg(p,cmd+" установлена.");return true;}
        if(cmd.equals("create")){if(!admin(s))return deny(s);msg(s,"Регистрация земель будет добавлена следующим этапом.");return true;}
        if(cmd.equals("ipoooreg")){if(!admin(s))return deny(s);msg(s,"Регистрация ИП/ООО будет добавлена следующим этапом.");return true;}
        if(cmd.equals("diamondlist")){if(!admin(s))return deny(s);scanLoadedContainers(s);return true;}
        return true;
    }

    private void giveRegistryBook(Player p){
        List<String> pages=new ArrayList<>();StringBuilder page=new StringBuilder("§lРЕЕСТР PrisonEconomy\n§0Сформировано: "+new Date()+"\n\n");
        ConfigurationSection loans=data.getConfigurationSection("loans");
        if(loans!=null)for(String id:loans.getKeys(false)){
            String path=loanPath(id);UUID lender=UUID.fromString(data.getString(path+".lender"));UUID borrower=UUID.fromString(data.getString(path+".borrower"));
            String entry="ДОГОВОР "+data.getString(path+".type")+"\nКредитор: "+playerName(lender)+"\nДолжник: "+playerName(borrower)+"\nВыдано: "+data.getInt(path+".amount")+" алм.\nСтавка: "+data.getDouble(path+".percent")+"% каждые "+data.getString(path+".intervalLabel","1d")+"\nНачислено периодов: "+(data.getLong(path+".accepted")<=0?0:Math.max(0,(System.currentTimeMillis()-data.getLong(path+".accepted"))/Math.max(1,data.getLong(path+".intervalMillis",86400000L))))+"\nК возврату сейчас: "+(long)owed(id)+" алм.\nСрок: "+(data.getLong(path+".due")<=0?"после принятия":new Date(data.getLong(path+".due")))+"\nСтатус: "+status(id)+"\n\n";
            if(page.length()+entry.length()>240){pages.add(page.toString());page=new StringBuilder();}page.append(entry);
        }
        pages.add(page.toString());
        ItemStack book=new ItemStack(Material.WRITTEN_BOOK);BookMeta meta=(BookMeta)book.getItemMeta();meta.setTitle("Реестр сервера");meta.setAuthor("PrisonEconomy");meta.setPages(pages);book.setItemMeta(meta);p.getInventory().addItem(book);msg(p,"Книга реестра выдана. Договоров: "+(loans==null?0:loans.getKeys(false).size()));
    }

    private void scanLoadedContainers(CommandSender s){
        int found=0;for(World w:Bukkit.getWorlds())for(var chunk:w.getLoadedChunks())for(BlockState state:chunk.getTileEntities()){
            if(state instanceof org.bukkit.block.Container container){int count=0;for(ItemStack item:container.getInventory().getContents())if(item!=null&&item.getType()==Material.DIAMOND)count+=item.getAmount();if(count>0){found++;msg(s,w.getName()+" "+state.getX()+", "+state.getY()+", "+state.getZ()+" — "+count+" алм.");}}
        }msg(s,"Проверка загруженных чанков завершена. Хранилищ найдено: "+found);
    }
    private boolean deny(CommandSender s){msg(s,"Недостаточно прав (требуется OP).");return true;}
    private boolean usage(CommandSender s,String u){msg(s,"Использование: "+u);return true;}

    @EventHandler public void onJoin(PlayerJoinEvent e){lastLocations.put(e.getPlayer().getUniqueId(),e.getPlayer().getLocation().clone());if(jailed.contains(e.getPlayer().getUniqueId()))e.getPlayer().setGameMode(GameMode.ADVENTURE);}
    @EventHandler public void onQuit(PlayerQuitEvent e){lastLocations.put(e.getPlayer().getUniqueId(),e.getPlayer().getLocation().clone());saveData();}
    @EventHandler public void onMove(PlayerMoveEvent e){if(e.getTo()!=null)lastLocations.put(e.getPlayer().getUniqueId(),e.getTo().clone());}
    @EventHandler public void onChat(AsyncPlayerChatEvent e){if(jailed.contains(e.getPlayer().getUniqueId())){e.setCancelled(true);e.getPlayer().sendMessage("Чат заблокирован в тюрьме.");}}
    @EventHandler public void onCommand(PlayerCommandPreprocessEvent e){if(jailed.contains(e.getPlayer().getUniqueId())&&!e.getPlayer().isOp()){e.setCancelled(true);e.getPlayer().sendMessage("Команды заблокированы в тюрьме.");}}
    @EventHandler public void onInteract(PlayerInteractEvent e){if(e.getItem()==null||e.getItem().getType()!=Material.STICK||!e.getItem().hasItemMeta())return;String name=e.getItem().getItemMeta().getDisplayName();if(name.equals(ChatColor.GOLD+"Проверка реестра земель")){e.setCancelled(true);e.getPlayer().sendMessage(ChatColor.GOLD+"Земельный реестр: проверка блока "+locString(e.getClickedBlock()==null?e.getPlayer().getLocation():e.getClickedBlock().getLocation()));}}
}
