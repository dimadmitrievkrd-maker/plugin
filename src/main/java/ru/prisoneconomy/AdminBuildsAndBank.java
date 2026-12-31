package ru.prisoneconomy;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class AdminBuildsAndBank implements Listener, CommandExecutor {
    private final JavaPlugin plugin;
    private final NamespacedKey blueprintKey;
    private final File accountsFile;
    private final YamlConfiguration accounts;
    private BukkitTask previewTask;

    private record Blueprint(String id, String title, int width, int depth, int height,
                             Material item, Particle particle) {}

    private static final Map<String, Blueprint> PLANS = Map.of(
        "bank", new Blueprint("bank", "АЛМАЗНЫЙ БАНК", 25, 17, 12, Material.DIAMOND_BLOCK, Particle.HAPPY_VILLAGER),
        "pvp", new Blueprint("pvp", "PVP-АРЕНА", 33, 33, 12, Material.CYAN_CONCRETE, Particle.ELECTRIC_SPARK),
        "food", new Blueprint("food", "ВКУСНО — И ТОЧКА", 21, 15, 9, Material.ORANGE_CONCRETE, Particle.FLAME),
        "prison", new Blueprint("prison", "ТЮРЬМА", 27, 19, 13, Material.IRON_BARS, Particle.ASH),
        "court", new Blueprint("court", "СУД", 25, 17, 12, Material.GOLD_BLOCK, Particle.END_ROD)
    );

    public AdminBuildsAndBank(JavaPlugin plugin) {
        this.plugin = plugin;
        this.blueprintKey = new NamespacedKey(plugin, "diamond_smp_blueprint");
        this.accountsFile = new File(plugin.getDataFolder(), "accounts.yml");
        this.accounts = YamlConfiguration.loadConfiguration(accountsFile);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (String command : List.of("bank", "вкусный", "кусный", "prison", "court", "money", "pay")) {
            PluginCommand c = plugin.getCommand(command);
            if (c != null) c.setExecutor(this);
        }
        previewTask = Bukkit.getScheduler().runTaskTimer(plugin, this::showPreviews, 10L, 10L);
    }

    private boolean admin(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("prisoneconomy.admin");
    }

    private void msg(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.AQUA + "[Diamond SMP] " + ChatColor.RESET + text);
    }

    private void saveAccounts() {
        try { accounts.save(accountsFile); }
        catch (IOException e) { plugin.getLogger().severe("Не удалось сохранить accounts.yml: " + e.getMessage()); }
    }

    private String balancePath(UUID id) { return "accounts." + id; }

    private long balance(UUID id) {
        return Math.max(0L, accounts.getLong(balancePath(id), 0L));
    }

    private boolean isBlueprint(ItemStack item) {
        return item != null && item.hasItemMeta()
            && item.getItemMeta().getPersistentDataContainer().has(blueprintKey, PersistentDataType.STRING);
    }

    private String blueprintId(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().get(blueprintKey, PersistentDataType.STRING);
    }

    private void giveBlueprint(Player player, String id) {
        Blueprint plan = PLANS.get(id);
        if (plan == null) return;
        ItemStack item = new ItemStack(plan.item());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "Чертёж: " + plan.title());
        meta.setLore(List.of(
            ChatColor.GRAY + "Держи в руке — появится контур постройки.",
            ChatColor.GRAY + "Поставь блок под собой, чтобы начать строительство.",
            ChatColor.YELLOW + "Размер: " + plan.width() + " × " + plan.depth() + " × " + plan.height()
        ));
        meta.getPersistentDataContainer().set(blueprintKey, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        overflow.values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
        msg(player, "Чертёж " + plan.title() + " выдан. Возьми его в руку, чтобы увидеть границы.");
    }

    @EventHandler
    public void onAdminPvpCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim();
        if (!raw.equalsIgnoreCase("/pvp arena")) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!admin(player)) { msg(player, "Эта команда доступна только администраторам."); return; }
        giveBlueprint(player, "pvp");
    }

    private void showPreviews() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (!isBlueprint(hand)) continue;
            Blueprint plan = PLANS.get(blueprintId(hand));
            if (plan == null) continue;
            Location base = player.getLocation().getBlock().getLocation();
            int x1 = base.getBlockX() - plan.width() / 2;
            int x2 = x1 + plan.width() - 1;
            int z1 = base.getBlockZ() - plan.depth() / 2;
            int z2 = z1 + plan.depth() - 1;
            int y1 = base.getBlockY();
            int y2 = y1 + plan.height() - 1;
            World world = base.getWorld();
            for (int y = y1; y <= y2; y += 2) {
                for (int x = x1; x <= x2; x += 2) {
                    particle(world, plan, x + .5, y + .5, z1 + .5);
                    particle(world, plan, x + .5, y + .5, z2 + .5);
                }
                for (int z = z1; z <= z2; z += 2) {
                    particle(world, plan, x1 + .5, y + .5, z + .5);
                    particle(world, plan, x2 + .5, y + .5, z + .5);
                }
            }
            for (int x = x1; x <= x2; x += 2) {
                particle(world, plan, x + .5, y1 + .2, z1 + .5);
                particle(world, plan, x + .5, y1 + .2, z2 + .5);
            }
            for (int z = z1; z <= z2; z += 2) {
                particle(world, plan, x1 + .5, y1 + .2, z + .5);
                particle(world, plan, x2 + .5, y1 + .2, z + .5);
            }
        }
    }

    private void particle(World world, Blueprint plan, double x, double y, double z) {
        world.spawnParticle(plan.particle(), x, y, z, 1, 0, 0, 0, 0);
    }

    @EventHandler
    public void onBlueprintPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (!isBlueprint(item)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!admin(player)) { msg(player, "Строить по чертежам могут только администраторы."); return; }
        String id = blueprintId(item);
        Blueprint plan = PLANS.get(id);
        if (plan == null) return;
        Location anchor = event.getBlockPlaced().getLocation();
        if (anchor.getY() + plan.height() >= anchor.getWorld().getMaxHeight()) {
            msg(player, "Здесь недостаточно места по высоте."); return;
        }
        build(plan, anchor);
        item.setAmount(item.getAmount() - 1);
        player.getInventory().setItemInMainHand(item.getAmount() <= 0 ? null : item);
        msg(player, "Постройка «" + plan.title() + "» завершена. Размер " +
            plan.width() + "×" + plan.depth() + ", высота " + plan.height() + ".");
    }

    private void put(World w, int x, int y, int z, Material material) {
        if (y < w.getMinHeight() || y >= w.getMaxHeight()) return;
        Block block = w.getBlockAt(x, y, z);
        block.setType(material, false);
    }

    private void fill(World w, int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) put(w, x, y, z, m);
    }

    private void build(Blueprint p, Location anchor) {
        World w = anchor.getWorld();
        int cx = anchor.getBlockX(), cz = anchor.getBlockZ(), y = anchor.getBlockY();
        int hx = p.width() / 2, hz = p.depth() / 2;
        int x1 = cx - hx, x2 = x1 + p.width() - 1, z1 = cz - hz, z2 = z1 + p.depth() - 1;
        Material dark = Material.POLISHED_DEEPSLATE;
        Material trim = Material.DEEPSLATE_BRICKS;
        Material floor = Material.POLISHED_DEEPSLATE;
        Material glass = Material.CYAN_STAINED_GLASS_PANE;
        if (p.id().equals("pvp")) { buildArena(w, cx, cz, y, hx, hz); return; }
        fill(w, x1, y, z1, x2, y, z2, floor);
        fill(w, x1, y + 1, z1, x2, y + p.height() - 1, z2, Material.AIR);
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            if (x == x1 || x == x2 || z == z1 || z == z2) {
                put(w, x, y + 1, z, dark);
                put(w, x, y + 2, z, trim);
                put(w, x, y + p.height() - 1, z, trim);
            }
        }
        for (int yy = y + 1; yy < y + p.height(); yy += 4) {
            for (int x : new int[]{x1 + 1, x2 - 1}) for (int z : new int[]{z1 + 1, z2 - 1})
                put(w, x, yy, z, Material.POLISHED_BLACKSTONE_BRICKS);
        }
        for (int x = x1 + 3; x < x2 - 2; x += 4) {
            for (int yy = y + 3; yy < y + p.height() - 2; yy++)
                put(w, x, yy, z1, glass);
        }
        for (int x = x1; x <= x2; x++) {
            put(w, x, y + p.height() - 1, z1, trim);
            put(w, x, y + p.height() - 1, z2, trim);
        }
        for (int z = z1; z <= z2; z++) {
            put(w, x1, y + p.height() - 1, z, trim);
            put(w, x2, y + p.height() - 1, z, trim);
        }
        int doorX = cx;
        for (int yy = y + 1; yy <= y + 2; yy++) {
            put(w, doorX, yy, z1, Material.AIR);
            put(w, doorX - 1, yy, z1, Material.AIR);
        }
        fill(w, cx - 2, y + p.height(), cz - 2, cx + 2, y + p.height(), cz + 2, dark);
        if (p.id().equals("bank")) buildBankSign(w, cx, y, z1);
        if (p.id().equals("food")) buildFoodSign(w, cx, y, z1);
        if (p.id().equals("prison")) buildPrison(w, cx, cz, y, x1, x2, z1, z2);
        if (p.id().equals("court")) buildCourt(w, cx, cz, y, x1, x2, z1, z2);
        decorateLights(w, x1, x2, z1, z2, y + 4);
        buildWalkway(w, cx, cz, y, z1 - 5);
    }

    private void buildArena(World w, int cx, int cz, int y, int hx, int hz) {
        int radius = Math.min(hx, hz);
        Material stone = Material.POLISHED_DEEPSLATE;
        Material cyan = Material.CYAN_CONCRETE;
        Material blue = Material.BLUE_CONCRETE;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            double d = Math.sqrt(x*x + z*z);
            if (d <= radius) {
                Material m = d > radius - 1.5 ? cyan : (Math.abs(x) <= 1 || Math.abs(z) <= 1 ? blue : stone);
                put(w, cx+x, y, cz+z, m);
            }
        }
        for (int yy = 1; yy <= 9; yy++) {
            for (int i = 0; i < 360; i += 5) {
                double a = Math.toRadians(i);
                int x = cx + (int)Math.round(Math.cos(a) * radius);
                int z = cz + (int)Math.round(Math.sin(a) * radius);
                put(w, x, y+yy, z, yy % 3 == 0 ? Material.CYAN_STAINED_GLASS : Material.DEEPSLATE_BRICKS);
            }
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45);
            int x = cx + (int)Math.round(Math.cos(a) * (radius-1));
            int z = cz + (int)Math.round(Math.sin(a) * (radius-1));
            fill(w, x-1, y+1, z-1, x+1, y+8, z+1, Material.POLISHED_BLACKSTONE_BRICKS);
            put(w, x, y+9, z, Material.SOUL_LANTERN);
        }
        fill(w, cx-4, y+1, cz-radius-2, cx+4, y+7, cz-radius-2, Material.BLACKSTONE);
        for (int x=cx-3; x<=cx+3; x++) put(w,x,y+4,cz-radius-2,Material.CYAN_CONCRETE);
        buildWalkway(w,cx,cz,y,cz-radius-7);
        decorateLights(w,cx-radius,cx+radius,cz-radius,cz+radius,y+2);
    }

    private void buildBankSign(World w, int cx, int y, int z) {
        fill(w,cx-7,y+6,z-1,cx+7,y+8,z-1,Material.BLUE_CONCRETE);
        for(int x=cx-6;x<=cx+6;x+=2) put(w,x,y+7,z-1,Material.LIGHT_BLUE_CONCRETE);
        fill(w,cx-1,y+6,z-2,cx+1,y+8,z-2,Material.DIAMOND_BLOCK);
    }

    private void buildFoodSign(World w, int cx, int y, int z) {
        fill(w,cx-7,y+5,z-1,cx+7,y+7,z-1,Material.BLACK_CONCRETE);
        put(w,cx-5,y+6,z-2,Material.RED_CONCRETE);
        put(w,cx-4,y+6,z-2,Material.ORANGE_CONCRETE);
        put(w,cx-3,y+6,z-2,Material.ORANGE_CONCRETE);
    }

    private void buildPrison(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        for(int x=x1+3;x<x2-2;x+=4) {
            fill(w,x,y+1,z1+2,x+2,y+4,z1+2,Material.IRON_BARS);
            put(w,x+1,y+1,z1+1,Material.RED_BED);
        }
        fill(w,cx-4,y+1,cz-2,cx+4,y+1,cz+2,Material.IRON_BLOCK);
        fill(w,cx-2,y+2,cz-1,cx+2,y+5,cz+1,Material.IRON_BARS);
    }

    private void buildCourt(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        fill(w,cx-6,y+1,z1+3,cx+6,y+2,z1+5,Material.DARK_OAK_PLANKS);
        fill(w,cx-4,y+3,z1+3,cx+4,y+7,z1+3,Material.SPRUCE_PLANKS);
        for(int x=cx-3;x<=cx+3;x+=2) put(w,x,y+4,z1+2,Material.GOLD_BLOCK);
        fill(w,cx-2,y+1,cz-2,cx+2,y+1,cz+2,Material.RED_CARPET);
    }

    private void decorateLights(World w,int x1,int x2,int z1,int z2,int y) {
        for(int x=x1+2;x<x2;x+=5) {
            put(w,x,y,z1+1,Material.LANTERN); put(w,x,y,z2-1,Material.LANTERN);
        }
        for(int z=z1+3;z<z2;z+=5) {
            put(w,x1+1,y,z,Material.LANTERN); put(w,x2-1,y,z,Material.LANTERN);
        }
    }

    private void buildWalkway(World w,int cx,int cz,int y,int endZ) {
        int startZ=cz-3;
        int low=Math.min(startZ,endZ), high=Math.max(startZ,endZ);
        fill(w,cx-3,y,low,cx+3,y,high,Material.POLISHED_ANDESITE);
        for(int z=low;z<=high;z++) {
            put(w,cx-3,y+1,z,Material.SEA_LANTERN);
            put(w,cx+3,y+1,z,Material.SEA_LANTERN);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("bank") || cmd.equals("вкусный") || cmd.equals("кусный") || cmd.equals("prison") || cmd.equals("court")) {
            if (!admin(sender)) { msg(sender,"Эта команда доступна только администраторам."); return true; }
            if (!(sender instanceof Player player)) { msg(sender,"Команду нужно выполнить в игре."); return true; }
            String id=switch(cmd) { case "bank" -> "bank"; case "вкусный","кусный" -> "food"; case "prison" -> "prison"; default -> "court"; };
            giveBlueprint(player,id);
            return true;
        }
        if (cmd.equals("money")) {
            if (!(sender instanceof Player player)) { msg(sender,"Команда доступна игроку."); return true; }
            if (args.length==0) { msg(player,"Баланс: "+balance(player.getUniqueId())+" алмазов. Внести: /money <число>; вывести: /money вывести <число>."); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("баланс")) { msg(player,"Баланс: "+balance(player.getUniqueId())+" алмазов."); return true; }
            boolean withdraw=args.length==2 && (args[0].equalsIgnoreCase("вывести") || args[0].equalsIgnoreCase("withdraw"));
            String amountText=withdraw?args[1]:(args.length==1?args[0]:"");
            long amount;
            try { amount=Long.parseLong(amountText); } catch(Exception ex) { msg(player,"Использование: /money <алмазы> или /money вывести <алмазы>."); return true; }
            if(amount<1 || amount>Integer.MAX_VALUE) { msg(player,"Количество должно быть от 1 до "+Integer.MAX_VALUE+"."); return true; }
            UUID id=player.getUniqueId();
            if(withdraw) {
                long current=balance(id);
                if(current<amount) { msg(player,"На счёте недостаточно алмазов. Баланс: "+current+"."); return true; }
                accounts.set(balancePath(id),current-amount); saveAccounts(); giveDiamonds(player,(int)amount);
                msg(player,"Выведено "+amount+" алмазов. Баланс: "+balance(id)+".");
            } else {
                if(countDiamonds(player)<amount) { msg(player,"В инвентаре недостаточно алмазов."); return true; }
                removeDiamonds(player,(int)amount);
                accounts.set(balancePath(id),balance(id)+amount); saveAccounts();
                msg(player,"Внесено "+amount+" алмазов. Баланс: "+balance(id)+".");
            }
            return true;
        }
        if (cmd.equals("pay")) {
            if (!(sender instanceof Player player)) { msg(sender,"Команда доступна игроку."); return true; }
            if(args.length!=2) { msg(player,"Использование: /pay <ник> <алмазы>."); return true; }
            Player target=Bukkit.getPlayerExact(args[0]);
            if(target==null) { msg(player,"Игрок должен быть онлайн."); return true; }
            if(target.equals(player)) { msg(player,"Нельзя переводить самому себе."); return true; }
            long amount;
            try { amount=Long.parseLong(args[1]); } catch(Exception ex) { msg(player,"Количество алмазов указано неверно."); return true; }
            if(amount<1) { msg(player,"Сумма должна быть больше нуля."); return true; }
            long current=balance(player.getUniqueId());
            if(current<amount) { msg(player,"Недостаточно средств. Баланс: "+current+"."); return true; }
            UUID targetId=target.getUniqueId();
            accounts.set(balancePath(player.getUniqueId()),current-amount);
            accounts.set(balancePath(targetId),balance(targetId)+amount);
            saveAccounts();
            msg(player,"Переведено "+amount+" алмазов игроку "+target.getName()+". Баланс: "+balance(player.getUniqueId())+".");
            msg(target,"Игрок "+player.getName()+" перевёл тебе "+amount+" алмазов. Баланс: "+balance(targetId)+".");
            return true;
        }
        return false;
    }

    private long countDiamonds(Player p) {
        long count=0;
        for(ItemStack item:p.getInventory().getStorageContents())
            if(item!=null && item.getType()==Material.DIAMOND) count+=item.getAmount();
        return count;
    }

    private void removeDiamonds(Player p,int amount) {
        int left=amount;
        for(int slot=0;slot<p.getInventory().getStorageContents().length && left>0;slot++) {
            ItemStack item=p.getInventory().getItem(slot);
            if(item==null || item.getType()!=Material.DIAMOND) continue;
            int take=Math.min(left,item.getAmount());
            item.setAmount(item.getAmount()-take);
            left-=take;
        }
        p.updateInventory();
    }

    private void giveDiamonds(Player p,int amount) {
        while(amount>0) {
            int stack=Math.min(64,amount);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(new ItemStack(Material.DIAMOND,stack));
            overflow.values().forEach(item->p.getWorld().dropItemNaturally(p.getLocation(),item));
            amount-=stack;
        }
    }
}
