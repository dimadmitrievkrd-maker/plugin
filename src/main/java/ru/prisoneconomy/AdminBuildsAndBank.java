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

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;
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
        "food", new Blueprint("food", "ВКУСНО — И ТОЧКА", 27, 21, 11, Material.ORANGE_CONCRETE, Particle.FLAME),
        "prison", new Blueprint("prison", "ТЮРЬМА", 27, 19, 13, Material.IRON_BARS, Particle.ASH),
        "court", new Blueprint("court", "СУД", 25, 17, 12, Material.GOLD_BLOCK, Particle.END_ROD),
        "prosecutor", new Blueprint("prosecutor", "ПРОКУРАТУРА", 31, 19, 12, Material.QUARTZ_BLOCK, Particle.HAPPY_VILLAGER),
        "city", new Blueprint("city", "ЦЕНТР DIAMOND SMP", 192, 192, 32, Material.BEACON, Particle.END_ROD)
    );

    public AdminBuildsAndBank(JavaPlugin plugin) {
        this.plugin = plugin;
        this.blueprintKey = new NamespacedKey(plugin, "diamond_smp_blueprint");
        this.accountsFile = new File(plugin.getDataFolder(), "accounts.yml");
        this.accounts = YamlConfiguration.loadConfiguration(accountsFile);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (String command : List.of("bank", "вкусный", "кусный", "prison", "court", "prokuratura", "прокуратура", "city", "money", "pay")) {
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
    public void onProsecutorCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+", 2);
        String label = parts[0].toLowerCase(Locale.ROOT);
        if (!label.equals("/prokuratura") && !label.equals("/прокуратура")
                && !label.equals("/diamondsmp:prokuratura") && !label.equals("/diamondsmp:прокуратура")) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!admin(player)) {
            msg(player, "Эта команда доступна только администраторам.");
            return;
        }
        giveBlueprint(player, "prosecutor");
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
        if (id.equals("city")) {
            item.setAmount(item.getAmount() - 1);
            player.getInventory().setItemInMainHand(item.getAmount() <= 0 ? null : item);
            buildLitematicCity(player, anchor);
            return;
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
        if (p.id().equals("pvp")) { buildArena(w, cx, cz, y, hx, hz); return; }
        if (p.id().equals("city")) { buildCityHub(w, cx, cz, y); return; }

        boolean bank = p.id().equals("bank");
        boolean prosecutor = p.id().equals("prosecutor");
        Material wall = bank ? Material.LIGHT_GRAY_CONCRETE : (prosecutor ? Material.CALCITE : (p.id().equals("food") ? Material.WHITE_CONCRETE : Material.DEEPSLATE_BRICKS));
        Material trim = bank ? Material.SMOOTH_QUARTZ : (prosecutor ? Material.QUARTZ_PILLAR : (p.id().equals("food") ? Material.ORANGE_TERRACOTTA : Material.POLISHED_DEEPSLATE));
        Material floor = bank ? Material.POLISHED_ANDESITE : (prosecutor ? Material.POLISHED_ANDESITE : (p.id().equals("food") ? Material.SMOOTH_QUARTZ : Material.POLISHED_DEEPSLATE));
        Material roof = bank ? Material.SMOOTH_STONE : (prosecutor ? Material.SMOOTH_QUARTZ : (p.id().equals("food") ? Material.ORANGE_CONCRETE : (p.id().equals("court") ? Material.POLISHED_ANDESITE : Material.DEEPSLATE_TILES)));

        // Полностью формируем объём здания: ровный пол, стены, угловые колонны и сплошную крышу.
        fill(w, x1, y, z1, x2, y, z2, floor);
        fill(w, x1, y + 1, z1, x2, y + p.height() - 2, z2, Material.AIR);
        for (int yy = y + 1; yy <= y + p.height() - 2; yy++) {
            for (int x = x1; x <= x2; x++) {
                put(w, x, yy, z1, wall); put(w, x, yy, z2, wall);
            }
            for (int z = z1; z <= z2; z++) {
                put(w, x1, yy, z, wall); put(w, x2, yy, z, wall);
            }
        }
        // Толстые опорные пилоны по углам и вдоль фасада.
        for (int[] corner : new int[][]{{x1,z1},{x1,z2},{x2,z1},{x2,z2}}) {
            fill(w, corner[0], y + 1, corner[1], corner[0], y + p.height() - 2, corner[1], trim);
        }
        for (int x = x1 + 4; x < x2 - 2; x += 6) {
            fill(w, x, y + 1, z1, x, y + p.height() - 2, z1, trim);
            fill(w, x, y + 1, z2, x, y + p.height() - 2, z2, trim);
        }
        for (int z = z1 + 4; z < z2 - 2; z += 6) {
            fill(w, x1, y + 1, z, x1, y + p.height() - 2, z, trim);
            fill(w, x2, y + 1, z, x2, y + p.height() - 2, z, trim);
        }
        // Панорамные окна с перемычками, не оставляем фасад голой коробкой.
        for (int x = x1 + 2; x <= x2 - 2; x++) {
            if ((x - x1) % 6 == 0) continue;
            for (int yy = y + 3; yy <= y + 5; yy++) {
                put(w, x, yy, z1, Material.GLASS_PANE);
                if (p.id().equals("food") || p.id().equals("bank")) put(w, x, yy, z2, Material.GLASS_PANE);
            }
        }
        for (int z = z1 + 2; z <= z2 - 2; z++) {
            if ((z - z1) % 6 == 0) continue;
            for (int yy = y + 3; yy <= y + 5; yy++) {
                put(w, x1, yy, z, Material.GLASS_PANE);
                put(w, x2, yy, z, Material.GLASS_PANE);
            }
        }
        // Центральный вход и широкая наружная ступень.
        for (int yy = y + 1; yy <= y + 3; yy++) {
            put(w, cx - 1, yy, z1, Material.AIR);
            put(w, cx, yy, z1, Material.AIR);
        }
        fill(w, cx - 3, y, z1 - 3, cx + 3, y, z1, Material.SMOOTH_STONE);
        fill(w, cx - 3, y + 1, z1 - 1, cx - 3, y + 1, z1 - 1, Material.LANTERN);
        fill(w, cx + 3, y + 1, z1 - 1, cx + 3, y + 1, z1 - 1, Material.LANTERN);

        // Сплошная крыша с карнизом, бортиком и световыми вставками.
        fill(w, x1 - 1, y + p.height() - 1, z1 - 1, x2 + 1, y + p.height() - 1, z2 + 1, roof);
        fill(w, x1 - 1, y + p.height(), z1 - 1, x2 + 1, y + p.height(), z2 + 1, trim);
        for (int x = x1 + 2; x <= x2 - 2; x += 5) {
            put(w, x, y + p.height() - 1, cz, Material.SEA_LANTERN);
        }
        // Внутренний потолок и светильники.
        for (int x = x1 + 3; x <= x2 - 3; x += 5)
            for (int z = z1 + 3; z <= z2 - 3; z += 5)
                put(w, x, y + p.height() - 2, z, Material.SEA_LANTERN);

        switch (p.id()) {
            case "bank" -> { buildBankSign(w, cx, y, z1); buildBankInterior(w,cx,cz,y,x1,x2,z1,z2); }
            case "food" -> { buildFoodSign(w, cx, y, z1); buildFoodRestaurant(w, cx, cz, y, x1, x2, z1, z2); }
            case "prison" -> buildPrison(w,cx,cz,y,x1,x2,z1,z2);
            case "court" -> buildCourt(w,cx,cz,y,x1,x2,z1,z2);
            case "prosecutor" -> { buildProsecutorSign(w,cx,y,z1); buildProsecutorInterior(w,cx,cz,y,x1,x2,z1,z2); }
        }
        decorateLights(w, x1, x2, z1, z2, y + 6);
        buildWalkway(w, cx, cz, y, z1 - 5);
    }



    // Загружает исходный Litematica-файл и размещает все 192×32×192 блока партиями.
    @SuppressWarnings("unchecked")
    private void buildLitematicCity(Player player, Location anchor) {
        try {
            File schematic = new File(plugin.getDataFolder(), "city.litematic");
            if (!schematic.isFile()) throw new IOException("Файл city.litematic не найден в папке plugins/DiamondSMP/");
            byte[] compressed = java.nio.file.Files.readAllBytes(schematic.toPath());
            Map<String,Object> root;
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(compressed)))) {
                int rootType = in.readUnsignedByte();
                if (rootType != 10) throw new IOException("Корневой тег NBT не является compound");
                in.readUTF();
                root = (Map<String,Object>) readNbtPayload(in, 10);
            }
            Map<String,Object> regions = (Map<String,Object>) root.get("Regions");
            Map<String,Object> region = (Map<String,Object>) regions.get("City");
            Map<String,Object> size = (Map<String,Object>) region.get("Size");
            int sx = ((Number)size.get("x")).intValue();
            int sy = ((Number)size.get("y")).intValue();
            int sz = ((Number)size.get("z")).intValue();
            List<Map<String,Object>> palette = (List<Map<String,Object>>) region.get("BlockStatePalette");
            byte[] packed = (byte[]) region.get("BlockStates");
            if (sx != 192 || sy != 32 || sz != 192) throw new IOException("Неожиданный размер схемы: "+sx+"×"+sz+"×"+sy);
            if (packed.length % 8 != 0) throw new IOException("Повреждён массив BlockStates");
            long[] words = new long[packed.length / 8];
            ByteBuffer bb = ByteBuffer.wrap(packed).order(ByteOrder.BIG_ENDIAN);
            for (int i=0;i<words.length;i++) words[i]=bb.getLong();
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size()-1));
            long mask = (1L << bits) - 1L;
            org.bukkit.block.data.BlockData[] states = new org.bukkit.block.data.BlockData[palette.size()];
            for (int i=0;i<palette.size();i++) states[i] = Bukkit.createBlockData((String)palette.get(i).get("Name"));
            int total = sx*sy*sz;
            if ((long)words.length*64 < (long)total*bits) throw new IOException("Массив BlockStates короче заявленного размера");
            int minX = anchor.getBlockX() - sx/2, minZ = anchor.getBlockZ() - sz/2, baseY = anchor.getBlockY();
            World world = anchor.getWorld();
            msg(player, "Схема загружена. Начинаю размещение 192×192×32 ("+total+" блоков)...");
            final int[] cursor = {0};
            Bukkit.getScheduler().runTaskTimer(plugin, task -> {
                int end = Math.min(total, cursor[0] + 12000);
                for (int index=cursor[0]; index<end; index++) {
                    long bitIndex = (long)index * bits;
                    int wordIndex = (int)(bitIndex >>> 6), offset = (int)(bitIndex & 63);
                    long value = words[wordIndex] >>> offset;
                    if (offset + bits > 64) value |= words[wordIndex+1] << (64-offset);
                    int paletteIndex = (int)(value & mask);
                    if (paletteIndex >= states.length) paletteIndex = 0;
                    int x = index % sx, z = (index / sx) % sz, y = index / (sx*sz);
                    world.getBlockAt(minX+x, baseY+y, minZ+z).setBlockData(states[paletteIndex], false);
                }
                cursor[0] = end;
                if (end >= total) {
                    task.cancel();
                    msg(player, "Город по Litematica построен. Размер 192×192, высота 32 блока.");
                }
            }, 1L, 1L);
        } catch (Exception ex) {
            plugin.getLogger().severe("Не удалось построить город из Litematica: "+ex.getMessage());
            msg(player, "Не удалось загрузить схему города: "+ex.getMessage());
        }
    }

    private static Object readNbtPayload(DataInputStream in, int type) throws IOException {
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> { int n=in.readInt(); byte[] a=new byte[n]; in.readFully(a); yield a; }
            case 8 -> in.readUTF();
            case 9 -> {
                int elementType=in.readUnsignedByte(), n=in.readInt();
                List<Object> list=new ArrayList<>(n);
                for(int i=0;i<n;i++) list.add(readNbtPayload(in,elementType));
                yield list;
            }
            case 10 -> {
                Map<String,Object> map=new LinkedHashMap<>();
                while(true) {
                    int childType=in.readUnsignedByte();
                    if(childType==0) break;
                    String name=in.readUTF();
                    if (name.equals("BlockStates") && childType == 7) {
                        int longCount=in.readInt();
                        byte[] packed=new byte[Math.multiplyExact(longCount,8)];
                        in.readFully(packed);
                        map.put(name,packed);
                    } else {
                        map.put(name,readNbtPayload(in,childType));
                    }
                }
                yield map;
            }
            case 11 -> { int n=in.readInt(); int[] a=new int[n]; for(int i=0;i<n;i++) a[i]=in.readInt(); yield a; }
            case 12 -> { int n=in.readInt(); long[] a=new long[n]; for(int i=0;i<n;i++) a[i]=in.readLong(); yield a; }
            default -> throw new IOException("Неизвестный тип NBT: "+type);
        };
    }

    private void buildCityHub(World w,int cx,int cz,int y) {
        // Представительный административный квартал: прокуратура, суд, тюрьма и центральный парк.
        fill(w,cx-47,y-1,cz-47,cx+47,y-1,cz+47,Material.STONE_BRICKS);
        fill(w,cx-47,y,cz-47,cx+47,y,cz+47,Material.GRASS_BLOCK);

        // Две главные улицы с тротуарами, бордюрами и разметкой.
        fill(w,cx-6,y,cz-47,cx+6,y,cz+47,Material.GRAY_CONCRETE);
        fill(w,cx-4,y,cz-47,cx+4,y,cz+47,Material.BLACKSTONE);
        fill(w,cx-47,y,cz-6,cx+47,y,cz+6,Material.GRAY_CONCRETE);
        fill(w,cx-47,y,cz-4,cx+47,y,cz+4,Material.BLACKSTONE);
        fill(w,cx-8,y,cz-47,cx-7,y,cz+47,Material.SMOOTH_STONE);
        fill(w,cx+7,y,cz-47,cx+8,y,cz+47,Material.SMOOTH_STONE);
        fill(w,cx-47,y,cz-8,cx+47,y,cz-7,Material.SMOOTH_STONE);
        fill(w,cx-47,y,cz+7,cx+47,y,cz+8,Material.SMOOTH_STONE);
        for(int i=-43;i<=43;i+=6) {
            fill(w,cx-1,y,cz+i,cx+1,y,cz+i+2,Material.WHITE_CONCRETE);
            fill(w,cx+i,y,cz-1,cx+i+2,y,cz+1,Material.WHITE_CONCRETE);
        }

        // Три самостоятельных учреждения с разной архитектурой и просторными интерьерами.
        buildCityBuilding(w,cx-29,cz-29,y,27,23,19,Material.CALCITE,Material.GREEN_CONCRETE,Material.LIGHT_BLUE_STAINED_GLASS,"prosecutor");
        buildCityBuilding(w,cx+29,cz-29,y,27,23,20,Material.SMOOTH_QUARTZ,Material.GOLD_BLOCK,Material.LIGHT_BLUE_STAINED_GLASS,"court");
        buildCityBuilding(w,cx,cz+32,y,31,25,18,Material.LIGHT_GRAY_CONCRETE,Material.POLISHED_DEEPSLATE,Material.LIGHT_BLUE_STAINED_GLASS,"prison");

        // Центральный парк: кольцевая прогулочная дорожка, газоны и цветочные клумбы.
        for(int x=-22;x<=22;x++) for(int z=-22;z<=22;z++) {
            double d=Math.sqrt(x*x+z*z);
            if(d<=22 && d>=18) put(w,cx+x,y,cz+z,Material.SMOOTH_STONE);
            if(d<18) put(w,cx+x,y,cz+z,Material.GRASS_BLOCK);
        }
        // Лучевые дорожки к фонтану.
        fill(w,cx-2,y,cz-18,cx+2,y,cz+18,Material.POLISHED_ANDESITE);
        fill(w,cx-18,y,cz-2,cx+18,y,cz+2,Material.POLISHED_ANDESITE);
        for(int a=0;a<360;a+=45) {
            double q=Math.toRadians(a);
            for(int r=5;r<=18;r++) {
                int px=cx+(int)Math.round(Math.cos(q)*r);
                int pz=cz+(int)Math.round(Math.sin(q)*r);
                put(w,px,y,pz,Material.MOSS_BLOCK);
            }
        }

        // Большой многоярусный фонтан в центре парка.
        fill(w,cx-7,y,cz-7,cx+7,y,cz+7,Material.QUARTZ_BLOCK);
        fill(w,cx-6,y+1,cz-6,cx+6,y+1,cz+6,Material.POLISHED_DIORITE);
        fill(w,cx-5,y+1,cz-5,cx+5,y+1,cz+5,Material.WATER);
        fill(w,cx-3,y+2,cz-3,cx+3,y+2,cz+3,Material.SMOOTH_QUARTZ);
        fill(w,cx-2,y+2,cz-2,cx+2,y+2,cz+2,Material.WATER);
        fill(w,cx-1,y+3,cz-1,cx+1,y+5,cz+1,Material.WATER);
        put(w,cx,y+6,cz,Material.SEA_LANTERN);

        // Четыре тематические клумбы, деревья, кусты и скамейки.
        int[][] gardens={{-13,-13},{13,-13},{-13,13},{13,13}};
        for(int[] d:gardens) {
            int gx=cx+d[0],gz=cz+d[1];
            fill(w,gx-4,y,gz-4,gx+4,y,gz+4,Material.MOSS_BLOCK);
            fill(w,gx-3,y+1,gz-3,gx+3,y+1,gz+3,Material.FLOWERING_AZALEA_LEAVES);
            fill(w,gx-1,y+1,gz-1,gx+1,y+1,gz+1,Material.GRASS_BLOCK);
            for(int[] p:new int[][]{{-2,-2},{2,-2},{-2,2},{2,2}}) {
                put(w,gx+p[0],y+2,gz+p[1],Material.PINK_TULIP);
            }
            put(w,gx-5,y+1,gz,Material.LANTERN);
            put(w,gx+5,y+1,gz,Material.LANTERN);
        }
        for(int[] d:new int[][]{{-19,0},{19,0},{0,-19},{0,19},{-16,-16},{16,-16},{-16,16},{16,16}}) {
            int tx=cx+d[0],tz=cz+d[1];
            fill(w,tx,y+1,tz,tx,y+6,tz,Material.OAK_LOG);
            fill(w,tx-2,y+4,tz-2,tx+2,y+7,tz+2,Material.OAK_LEAVES);
            put(w,tx-3,y+1,tz,Material.LANTERN);
            put(w,tx+3,y+1,tz,Material.LANTERN);
        }
        // Декоративная беседка у парковой дорожки.
        int gx=cx-10,gz=cz+10;
        fill(w,gx-4,y+1,gz-4,gx+4,y+1,gz+4,Material.SPRUCE_PLANKS);
        for(int[] p:new int[][]{{-4,-4},{4,-4},{-4,4},{4,4}})
            fill(w,gx+p[0],y+2,gz+p[1],gx+p[0],y+5,gz+p[1],Material.SPRUCE_LOG);
        fill(w,gx-5,y+6,gz-5,gx+5,y+6,gz+5,Material.SPRUCE_SLAB);
        fill(w,gx-3,y+7,gz-3,gx+3,y+7,gz+3,Material.SPRUCE_PLANKS);
        for(int[] p:new int[][]{{-2,0},{2,0},{0,-2},{0,2}})
            put(w,gx+p[0],y+2,gz+p[1],Material.DARK_OAK_STAIRS);

        // Уличные фонари и аккуратные входные площади перед учреждениями.
        for(int[] d:new int[][]{{-29,-16},{29,-16},{0,18}}) {
            int lx=cx+d[0],lz=cz+d[1];
            fill(w,lx,y+1,lz,lx,y+5,lz,Material.IRON_BARS);
            put(w,lx,y+6,lz,Material.SEA_LANTERN);
            put(w,lx-1,y+5,lz,Material.IRON_BARS);
            put(w,lx+1,y+5,lz,Material.IRON_BARS);
        }
    }

    private void buildCityBuilding(World w,int cx,int cz,int y,int width,int depth,int height,
                                   Material wall,Material accent,Material glass,String type) {
        int x1=cx-width/2,x2=x1+width-1,z1=cz-depth/2,z2=z1+depth-1;
        // Тёплая каменная база и чистый пол.
        fill(w,x1-1,y-1,z1-1,x2+1,y-1,z2+1,Material.STONE_BRICKS);
        fill(w,x1,y,z1,x2,y,z2,Material.SMOOTH_QUARTZ);
        fill(w,x1+1,y+1,z1+1,x2-1,y+height-2,z2-1,Material.AIR);

        // Первый этаж — прозрачная витрина, верхние этажи — ритмичный фасад.
        for(int yy=y+1;yy<=y+height-2;yy++) {
            for(int x=x1;x<=x2;x++){put(w,x,yy,z1,wall);put(w,x,yy,z2,wall);}
            for(int z=z1;z<=z2;z++){put(w,x1,yy,z,wall);put(w,x2,yy,z,wall);}
        }
        for(int x=x1+2;x<=x2-2;x+=5) {
            fill(w,x,y+1,z1,x,y+height-2,z1,accent);
            fill(w,x,y+1,z2,x,y+height-2,z2,accent);
        }
        for(int z=z1+2;z<=z2-2;z+=5) {
            fill(w,x1,y+1,z,x1,y+height-2,z,accent);
            fill(w,x2,y+1,z,x2,y+height-2,z,accent);
        }
        // Большие окна с толстыми рамами и горизонтальными поясами.
        for(int x=x1+2;x<=x2-2;x++) {
            for(int yy=y+2;yy<=y+5;yy++) {
                if((x-x1)%5!=0) {put(w,x,yy,z1,glass);put(w,x,yy,z2,glass);}
            }
            for(int yy=y+8;yy<=y+height-4;yy++) {
                if((x-x1)%5!=0 && yy%5!=0) {put(w,x,yy,z1,glass);put(w,x,yy,z2,glass);}
            }
        }
        for(int z=z1+2;z<=z2-2;z++) for(int yy=y+2;yy<=y+5;yy++) {
            if((z-z1)%5!=0){put(w,x1,yy,z,glass);put(w,x2,yy,z,glass);}
        }
        fill(w,x1-1,y+6,z1-1,x2+1,y+6,z2+1,accent);
        fill(w,x1-1,y+height-1,z1-1,x2+1,y+height-1,z2+1,accent);
        fill(w,x1-2,y+height,z1-2,x2+2,y+height,z2+2,Material.SMOOTH_QUARTZ);
        // Ступенчатый парапет и крыша с техническими блоками.
        fill(w,x1+2,y+height,z1+2,x2-2,y+height,z2-2,Material.LIGHT_GRAY_CONCRETE);
        fill(w,cx-3,y+height+1,cz-3,cx+3,y+height+2,cz+3,wall);
        fill(w,cx-2,y+height+3,cz-2,cx+2,y+height+3,cz+2,accent);
        for(int x=x1+3;x<=x2-3;x+=5) put(w,x,y+height+1,cz,Material.SEA_LANTERN);

        // Парадный вход с козырьком и широкими ступенями на южном фасаде.
        fill(w,cx-2,y+1,z2,cx+2,y+4,z2,Material.AIR);
        put(w,cx-1,y+1,z2,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx,y+1,z2,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx-1,y+2,z2,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx,y+2,z2,Material.LIGHT_BLUE_STAINED_GLASS);
        fill(w,cx-4,y+5,z2-2,cx+4,y+5,z2+2,accent);
        fill(w,cx-4,y,z2+1,cx+4,y,z2+4,Material.SMOOTH_STONE);
        for(int x=cx-3;x<=cx+3;x+=2) put(w,x,y+6,z2+1,Material.SEA_LANTERN);

        // Интерьер: стойка, рабочие места и световой потолок.
        for(int x=x1+3;x<=x2-3;x+=4) for(int z=z1+3;z<=z2-3;z+=4)
            put(w,x,y+height-3,z,Material.SEA_LANTERN);
        fill(w,cx-6,y+1,cz-1,cx+6,y+2,cz-1,Material.DARK_OAK_PLANKS);
        fill(w,cx-5,y+3,cz-1,cx+5,y+3,cz-1,accent);
        for(int x=cx-4;x<=cx+4;x+=2) put(w,x,y+1,cz+2,Material.DARK_OAK_STAIRS);
        for(int z=z1+3;z<=z2-3;z+=4) {
            put(w,x1+3,y+1,z,Material.FLOWER_POT);
            put(w,x2-3,y+1,z,Material.FLOWER_POT);
        }
        // У каждого учреждения своя узнаваемая центральная композиция на крыше.
        if(type.equals("bank")) {
            fill(w,cx-7,y+height+1,cz-1,cx+7,y+height+1,cz+1,Material.GOLD_BLOCK);
            fill(w,cx-1,y+height+2,cz-1,cx+1,y+height+5,cz+1,Material.DIAMOND_BLOCK);
        } else if(type.equals("food")) {
            fill(w,cx-8,y+height+1,cz-1,cx+8,y+height+2,cz+1,Material.RED_CONCRETE);
            fill(w,cx-6,y+height+3,cz-1,cx+6,y+height+3,cz+1,Material.ORANGE_CONCRETE);
        } else if(type.equals("prosecutor")) {
            fill(w,cx-5,y+height+1,cz-1,cx+5,y+height+1,cz+1,Material.GREEN_CONCRETE);
            fill(w,cx-1,y+height+2,cz-1,cx+1,y+height+5,cz+1,Material.GOLD_BLOCK);
        } else if(type.equals("prison")) {
            fill(w,cx-9,y+height+1,cz-1,cx+9,y+height+1,cz+1,Material.POLISHED_DEEPSLATE);
            fill(w,cx-1,y+height+2,cz-1,cx+1,y+height+5,cz+1,Material.IRON_BLOCK);
            for(int x=cx-7;x<=cx+7;x+=4) put(w,x,y+height+2,cz,Material.IRON_BARS);
        } else {
            fill(w,cx-7,y+height+1,cz-1,cx+7,y+height+1,cz+1,Material.GOLD_BLOCK);
            fill(w,cx-1,y+height+2,cz-1,cx+1,y+height+4,cz+1,Material.QUARTZ_PILLAR);
        }
    }

    private void buildArena(World w, int cx, int cz, int y, int hx, int hz) {
        int radius = Math.min(hx, hz);
        Material stone = Material.POLISHED_DEEPSLATE;
        Material cyan = Material.CYAN_CONCRETE;
        Material blue = Material.BLUE_CONCRETE;
        // Круглая арена с многоцветным центральным знаком и кольцевыми дорожками.
        for (int x=-radius;x<=radius;x++) for (int z=-radius;z<=radius;z++) {
            double d=Math.sqrt(x*x+z*z);
            if(d<=radius) {
                Material m=d>radius-1.5?cyan:(d>radius-3?Material.DEEPSLATE_TILES:stone);
                if(d<5 && (Math.abs(x)<=1 || Math.abs(z)<=1)) m=blue;
                if(d<2.5) m=Material.LIGHT_BLUE_CONCRETE;
                put(w,cx+x,y,cz+z,m);
            }
        }
        // Высокая круговая стена, пилоны и зубчатый парапет.
        for(int yy=1;yy<=9;yy++) for(int a=0;a<360;a+=3) {
            double angle=Math.toRadians(a);
            int x=cx+(int)Math.round(Math.cos(angle)*(radius-2));
            int z=cz+(int)Math.round(Math.sin(angle)*(radius-2));
            put(w,x,y+yy,z,yy==1||yy==9?Material.POLISHED_DEEPSLATE:
                (yy%3==0?Material.CYAN_STAINED_GLASS:Material.DEEPSLATE_BRICKS));
        }
        for(int a=0;a<360;a+=15) {
            double angle=Math.toRadians(a);
            int x=cx+(int)Math.round(Math.cos(angle)*(radius-2));
            int z=cz+(int)Math.round(Math.sin(angle)*(radius-2));
            fill(w,x-1,y+9,z-1,x+1,y+10,z+1,Material.POLISHED_BLACKSTONE_BRICKS);
            put(w,x,y+11,z,Material.SOUL_LANTERN);
        }
        // Трибуны по четырём сторонам, ступени и фонари.
        for(int side=-1;side<=1;side+=2) {
            for(int row=0;row<3;row++) {
                int offset=radius-6+row*2;
                for(int t=-6;t<=6;t++) {
                    int x= side<0?cx+t:cx+t;
                    int z=cz+side*offset;
                    put(w,x,y+1+row,z,Material.POLISHED_BLACKSTONE_STAIRS);
                }
            }
        }
        for(int side=-1;side<=1;side+=2) for(int t=-6;t<=6;t++) {
            put(w,cx+side*(radius-5),y+2,cz+t,Material.CYAN_STAINED_GLASS);
            put(w,cx+side*(radius-5),y+3,cz+t,Material.CYAN_STAINED_GLASS);
        }
        // Главный вход, лестница и высокая табличка PVP.
        fill(w,cx-4,y+1,cz-radius-3,cx+4,y+6,cz-radius-3,Material.BLACKSTONE);
        fill(w,cx-3,y+3,cz-radius-4,cx+3,y+5,cz-radius-4,Material.CYAN_CONCRETE);
        fill(w,cx-2,y+1,cz-radius-2,cx+2,y+2,cz-radius+1,Material.POLISHED_DEEPSLATE);
        for(int x=cx-3;x<=cx+3;x+=2) put(w,x,y+7,cz-radius-3,Material.SOUL_LANTERN);
        // Световые колонны на четырёх сторонах.
        for(int[] d:new int[][]{{0,-1},{0,1},{-1,0},{1,0}}) {
            int x=cx+d[0]*(radius-3),z=cz+d[1]*(radius-3);
            fill(w,x-1,y+1,z-1,x+1,y+7,z+1,Material.POLISHED_BLACKSTONE_BRICKS);
            put(w,x,y+8,z,Material.SOUL_LANTERN);
        }
        // Бирюзовая окантовка арены.
        for(int a=0;a<360;a+=4) {
            double angle=Math.toRadians(a);
            int x=cx+(int)Math.round(Math.cos(angle)*(radius-1));
            int z=cz+(int)Math.round(Math.sin(angle)*(radius-1));
            put(w,x,y+1,z,Material.SEA_LANTERN);
        }
    }

    private void buildBankSign(World w, int cx, int y, int z) {
        // Чистый сине-белый фасад банка без надписей и чёрной облицовки.
        fill(w,cx-9,y+6,z-1,cx+9,y+8,z-1,Material.BLUE_CONCRETE);
        fill(w,cx-8,y+5,z-2,cx+8,y+5,z-2,Material.SMOOTH_QUARTZ);
        fill(w,cx-2,y+6,z-2,cx+2,y+8,z-2,Material.LIGHT_BLUE_STAINED_GLASS);
        fill(w,cx-1,y+7,z-3,cx+1,y+7,z-3,Material.DIAMOND_BLOCK);
        for(int x=cx-9;x<=cx+9;x++) {
            put(w,x,y+9,z-1,Material.SMOOTH_QUARTZ);
            put(w,x,y+5,z-1,Material.LIGHT_BLUE_CONCRETE);
        }
    }

    private void buildBankInterior(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        // Светлый современный банковский холл с панорамными соединёнными окнами.
        fill(w,cx-8,y+1,z1+5,cx+8,y+2,z1+5,Material.SMOOTH_QUARTZ);
        fill(w,cx-8,y+3,z1+5,cx+8,y+3,z1+5,Material.BLUE_CARPET);
        for(int x=cx-6;x<=cx+6;x+=6) {
            fill(w,x-1,y+1,z1+7,x+1,y+2,z1+7,Material.QUARTZ_BLOCK);
            put(w,x,y+3,z1+7,Material.SEA_LANTERN);
        }
        // Места ожидания с белыми сиденьями и синими акцентами.
        for(int x=cx-7;x<=cx+7;x+=7) {
            put(w,x,y+1,cz-1,Material.QUARTZ_STAIRS);
            put(w,x,y+1,cz+1,Material.QUARTZ_STAIRS);
            put(w,x,y+2,cz,Material.LIGHT_BLUE_CARPET);
        }
        // Три стойки обслуживания, общие стеклянные панели между опорами.
        for(int x=cx-7;x<=cx+7;x+=7) {
            fill(w,x-2,y+1,z2-6,x+2,y+2,z2-6,Material.SMOOTH_QUARTZ);
            for(int gx=x-2;gx<=x+2;gx++) put(w,gx,y+3,z2-6,Material.GLASS_PANE);
            put(w,x,y+1,z2-5,Material.LECTERN);
            put(w,x,y+2,z2-7,Material.SEA_LANTERN);
        }
        // Светлая защищённая депозитная зона с металлическими дверями.
        fill(w,cx-5,y+1,z2-4,cx+5,y+5,z2-4,Material.IRON_BLOCK);
        fill(w,cx-4,y+1,z2-3,cx+4,y+4,z2-3,Material.AIR);
        fill(w,cx-2,y+1,z2-4,cx+2,y+2,z2-4,Material.AIR);
        for(int x=cx-3;x<=cx+3;x+=2) {
            put(w,x,y+1,z2-2,Material.CHEST);
            put(w,x,y+2,z2-2,Material.IRON_TRAPDOOR);
        }
        fill(w,cx-5,y+5,z2-5,cx+5,y+5,z2-2,Material.IRON_BLOCK);
        for(int x=cx-8;x<=cx+8;x+=4) put(w,x,y+1,cz+3,Material.FLOWER_POT);
        // Вертикальные белые пилоны и дополнительные световые полосы.
        for(int x=cx-9;x<=cx+9;x+=6) {
            fill(w,x,y+1,z1+2,x,y+5,z1+2,Material.QUARTZ_PILLAR);
            put(w,x,y+6,z1+2,Material.SEA_LANTERN);
        }
    }

    private void buildFoodSign(World w, int cx, int y, int z) {
        // Большая фирменная вывеска: красно-оранжевая эмблема на светлом фасаде.
        fill(w,cx-10,y+6,z-2,cx+10,y+9,z-2,Material.WHITE_CONCRETE);
        fill(w,cx-9,y+5,z-2,cx+9,y+5,z-2,Material.ORANGE_CONCRETE);
        fill(w,cx-9,y+10,z-2,cx+9,y+10,z-2,Material.RED_CONCRETE);
        // Крупная стилизованная буква «В» / фирменный знак.
        fill(w,cx-7,y+7,z-3,cx-5,y+9,z-3,Material.RED_CONCRETE);
        fill(w,cx-4,y+7,z-3,cx-2,y+9,z-3,Material.ORANGE_CONCRETE);
        fill(w,cx-7,y+8,z-4,cx-2,y+8,z-4,Material.ORANGE_CONCRETE);
        // Световая рамка и декоративные торцевые панели.
        for(int x=cx-10;x<=cx+10;x++) {
            put(w,x,y+6,z-3,Material.SEA_LANTERN);
            put(w,x,y+9,z-3,Material.SEA_LANTERN);
        }
        fill(w,cx-11,y+6,z-2,cx-11,y+9,z-2,Material.RED_CONCRETE);
        fill(w,cx+11,y+6,z-2,cx+11,y+9,z-2,Material.RED_CONCRETE);
        // Козырёк над входом с глубиной и контрастной кромкой.
        fill(w,cx-7,y+5,z-4,cx+7,y+5,z+1,Material.ORANGE_CONCRETE);
        fill(w,cx-7,y+4,z-4,cx+7,y+4,z+1,Material.RED_CONCRETE);
        for(int x=cx-6;x<=cx+6;x+=3) put(w,x,y+4,z,Material.SEA_LANTERN);
    }

    private void buildFoodRestaurant(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        // Светлый современный ресторан с тёплой оранжево-красной отделкой.
        // Витражный фасад: широкие окна разбиты аккуратными вертикальными стойками.
        fill(w,x1+1,y+1,z1+1,x2-1,y+1,z2-1,Material.SMOOTH_QUARTZ);
        for(int x=x1+2;x<=x2-2;x++) {
            for(int yy=y+2;yy<=y+6;yy++) {
                put(w,x,yy,z1,Material.GLASS);
            }
        }
        for(int x=x1+2;x<=x2-2;x+=6) {
            fill(w,x,y+2,z1,x,y+6,z1,Material.ORANGE_TERRACOTTA);
            fill(w,x,y+2,z1-1,x,y+6,z1-1,Material.WHITE_CONCRETE);
        }
        // Низ витрин и верхняя красно-оранжевая лента.
        fill(w,x1+1,y+1,z1,x2-1,y+1,z1,Material.SMOOTH_QUARTZ);
        fill(w,x1+1,y+7,z1-1,x2-1,y+7,z1-1,Material.RED_CONCRETE);
        fill(w,x1+1,y+8,z1-1,x2-1,y+8,z1-1,Material.ORANGE_CONCRETE);
        // Боковые панорамные окна с белыми рамами.
        for(int z=z1+2;z<=z2-2;z++) for(int yy=y+2;yy<=y+6;yy++) {
            put(w,x1,yy,z,Material.GLASS);
            put(w,x2,yy,z,Material.GLASS);
        }
        for(int z=z1+3;z<=z2-3;z+=5) {
            fill(w,x1, y+2,z,x1,y+6,z,Material.WHITE_CONCRETE);
            fill(w,x2, y+2,z,x2,y+6,z,Material.WHITE_CONCRETE);
        }
        // Центральный вход: двойные стеклянные двери и широкая площадка.
        fill(w,cx-2,y+1,z1,cx+2,y+3,z1,Material.AIR);
        put(w,cx-1,y+1,z1,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx,y+1,z1,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx-1,y+2,z1,Material.LIGHT_BLUE_STAINED_GLASS);
        put(w,cx,y+2,z1,Material.LIGHT_BLUE_STAINED_GLASS);
        fill(w,cx-5,y,z1-4,cx+5,y,z1,Material.SMOOTH_STONE);
        for(int x=cx-5;x<=cx+5;x+=2) put(w,x,y+1,z1-2,Material.SEA_LANTERN);
        // Декоративные угловые пилоны, цветочные ящики и мягкое освещение.
        for(int x:new int[]{x1+1,x2-1}) {
            fill(w,x,y+1,z1+1,x,y+7,z1+1,Material.ORANGE_TERRACOTTA);
            put(w,x,y+8,z1+1,Material.SEA_LANTERN);
        }
        for(int x=cx-8;x<=cx+8;x+=4) {
            put(w,x,y+1,z1+2,Material.FLOWER_POT);
            put(w,x,y+1,z2-2,Material.FLOWER_POT);
        }
        // Пол с шахматным рисунком и проходом от входа к стойке.
        for(int x=x1+2;x<=x2-2;x++) for(int z=z1+2;z<=z2-2;z++) {
            Material tile=((x+z)&1)==0?Material.SMOOTH_QUARTZ:Material.POLISHED_ANDESITE;
            put(w,x,y,z,tile);
        }
        fill(w,cx-1,y,z1+2,cx+1,y,z2-3,Material.WHITE_CONCRETE);
        // Стойка заказа и выдачи с красно-оранжевыми вставками.
        fill(w,cx-8,y+1,z1+7,cx+8,y+2,z1+7,Material.SMOOTH_QUARTZ);
        fill(w,cx-8,y+3,z1+7,cx+8,y+3,z1+7,Material.WHITE_CARPET);
        for(int x=cx-7;x<=cx+7;x+=2) put(w,x,y+3,z1+7,(x%4==0)?Material.RED_CARPET:Material.ORANGE_CARPET);
        for(int x=cx-6;x<=cx+6;x+=6) {
            put(w,x,y+1,z1+6,Material.BARREL);
            put(w,x,y+2,z1+6,Material.IRON_TRAPDOOR);
            put(w,x,y+3,z1+6,Material.LANTERN);
        }
        // Меню над кассой: крупная тёмная панель с контрастными световыми секциями.
        fill(w,cx-7,y+5,z1+3,cx+7,y+6,z1+3,Material.BLACK_CONCRETE);
        for(int x=cx-6;x<=cx+6;x+=3) {
            fill(w,x,y+5,z1+2,x+1,y+5,z1+2,Material.ORANGE_CONCRETE);
            put(w,x,y+6,z1+2,Material.SEA_LANTERN);
        }
        // Кухня за перегородкой: рабочие поверхности, оборудование и вытяжка.
        int kitchenZ=z2-5;
        fill(w,cx-9,y+1,kitchenZ,cx+9,y+2,kitchenZ,Material.SMOOTH_QUARTZ);
        fill(w,cx-9,y+3,kitchenZ,cx+9,y+3,kitchenZ,Material.WHITE_CARPET);
        for(int x=cx-7;x<=cx+7;x+=3) {
            put(w,x,y+1,kitchenZ-1,Material.BARREL);
            put(w,x,y+2,kitchenZ-1,Material.IRON_TRAPDOOR);
        }
        put(w,cx-6,y+1,kitchenZ+1,Material.SMOKER);
        put(w,cx-3,y+1,kitchenZ+1,Material.FURNACE);
        put(w,cx,y+1,kitchenZ+1,Material.BLAST_FURNACE);
        put(w,cx+3,y+1,kitchenZ+1,Material.SMOKER);
        put(w,cx+6,y+1,kitchenZ+1,Material.CAULDRON);
        fill(w,cx-8,y+5,kitchenZ-1,cx+8,y+5,kitchenZ-1,Material.IRON_BLOCK);
        for(int x=cx-7;x<=cx+7;x+=2) put(w,x,y+4,kitchenZ-2,Material.LANTERN);
        // Стеклянная перегородка кухни — видно оборудование, но зал отделён.
        for(int x=cx-9;x<=cx+9;x++) {
            if(Math.abs(x-cx)>2) {
                put(w,x,y+3,kitchenZ+2,Material.GLASS_PANE);
                put(w,x,y+4,kitchenZ+2,Material.GLASS_PANE);
            }
        }
        // Уютные кабинки: диваны, столики, фонари и растения.
        int[][] booths={{cx-6,cz-1},{cx+6,cz-1},{cx-6,cz+5},{cx+6,cz+5}};
        for(int[] b:booths) {
            int tx=b[0],tz=b[1];
            fill(w,tx-2,y+1,tz-1,tx+2,y+1,tz-1,Material.RED_CONCRETE);
            fill(w,tx-2,y+2,tz-1,tx+2,y+2,tz-1,Material.RED_CARPET);
            fill(w,tx-1,y+1,tz+1,tx+1,y+1,tz+1,Material.DARK_OAK_SLAB);
            put(w,tx-1,y+1,tz,Material.DARK_OAK_STAIRS);
            put(w,tx+1,y+1,tz,Material.DARK_OAK_STAIRS);
            put(w,tx,y+2,tz+1,Material.FLOWER_POT);
            put(w,tx,y+3,tz,Material.LANTERN);
        }
        // Подвесные световые линии и декоративные потолочные балки.
        for(int x=x1+3;x<=x2-3;x+=4) {
            fill(w,x,y+6,cz-2,x,y+6,cz+2,Material.ORANGE_CONCRETE);
            put(w,x,y+5,cz,Material.SEA_LANTERN);
        }
        for(int z=z1+3;z<=z2-3;z+=5) {
            put(w,x1+2,y+5,z,Material.LANTERN);
            put(w,x2-2,y+5,z,Material.LANTERN);
        }
        // Вертикальные стойки окон и наружные декоративные светильники.
        for(int x=x1+2;x<=x2-2;x+=6) {
            put(w,x,y+2,z1-1,Material.SEA_LANTERN);
            put(w,x,y+6,z1-1,Material.SEA_LANTERN);
        }
    }

    private void buildPrison(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        // Центральный коридор и четыре полноценных камеры по обеим сторонам.
        fill(w,cx-1,y+1,z1+3,cx+1,y+1,z2-3,Material.SMOOTH_STONE);
        for(int side:new int[]{-1,1}) {
            int wallX=cx+side*3;
            for(int z=z1+3;z<=z2-4;z+=5) {
                int cellZ=z;
                int cellX1=Math.min(cx+side*5,cx+side*10);
                int cellX2=Math.max(cx+side*5,cx+side*10);
                fill(w,cellX1,y+1,cellZ,cellX2,y+4,cellZ,Material.IRON_BARS);
                fill(w,cellX1,y+1,cellZ+1,cellX2,y+4,cellZ+1,Material.IRON_BARS);
                int innerX=cx+side*7;
                put(w,innerX,y+1,cellZ+3,Material.RED_BED);
                put(w,innerX,y+1,cellZ+4,Material.BARREL);
                put(w,innerX,y+2,cellZ+4,Material.IRON_TRAPDOOR);
                put(w,cx+side*4,y+2,cellZ+2,Material.LANTERN);
            }
            fill(w,wallX,y+1,z1+3,wallX,y+5,z2-3,Material.DEEPSLATE_BRICKS);
            for(int z=z1+4;z<z2-3;z+=5) put(w,wallX,y+3,z,Material.IRON_BARS);
        }
        // Пост охраны, ресепшен и общая зона.
        fill(w,cx-5,y+1,z1+4,cx+5,y+2,z1+4,Material.DARK_OAK_PLANKS);
        put(w,cx,y+3,z1+4,Material.LANTERN);
        fill(w,cx-4,y+1,cz+2,cx+4,y+1,cz+5,Material.POLISHED_DEEPSLATE);
        for(int x=cx-3;x<=cx+3;x+=3) {
            put(w,x,y+1,cz+4,Material.DARK_OAK_STAIRS);
            put(w,x,y+2,cz+3,Material.DARK_OAK_SLAB);
        }
        // Тренировочная зона и инвентарь охраны.
        put(w,cx-7,y+1,z2-4,Material.BARREL);
        put(w,cx-6,y+1,z2-4,Material.BARREL);
        put(w,cx+6,y+1,z2-4,Material.BARREL);
        put(w,cx+7,y+1,z2-4,Material.BARREL);
        put(w,cx+6,y+1,z2-6,Material.IRON_BLOCK);
        put(w,cx+7,y+1,z2-6,Material.IRON_BARS);
        put(w,cx+8,y+1,z2-6,Material.IRON_BARS);
        for(int x=cx-8;x<=cx+8;x+=4) put(w,x,y+6,cz,Material.LANTERN);
    }


    private void buildProsecutorSign(World w,int cx,int y,int z) {
        // Светлая парадная эмблема прокуратуры: золотые весы на бело-зелёном фоне.
        fill(w,cx-10,y+6,z-1,cx+10,y+9,z-1,Material.SMOOTH_QUARTZ);
        fill(w,cx-8,y+7,z-2,cx+8,y+8,z-2,Material.GREEN_CONCRETE);
        fill(w,cx-1,y+6,z-2,cx+1,y+9,z-2,Material.GOLD_BLOCK);
        put(w,cx,y+10,z-1,Material.QUARTZ_BLOCK);
        put(w,cx-4,y+7,z-2,Material.GOLD_BLOCK);
        put(w,cx+4,y+7,z-2,Material.GOLD_BLOCK);
        put(w,cx-5,y+6,z-2,Material.GOLD_BLOCK);
        put(w,cx+5,y+6,z-2,Material.GOLD_BLOCK);
        fill(w,cx-7,y+5,z-1,cx+7,y+5,z-1,Material.MOSS_BLOCK);
        for(int x=cx-10;x<=cx+10;x+=5) put(w,x,y+10,z-1,Material.SEA_LANTERN);
    }

    private void buildProsecutorInterior(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        // Центральный широкий коридор, две отдельные комнаты по его сторонам.
        fill(w,cx-2,y+1,z1+2,cx+2,y+1,z2-2,Material.LIGHT_GRAY_CONCRETE);
        for(int z=z1+6;z<=z2-3;z++) {
            put(w,cx-3,y+1,z,Material.QUARTZ_PILLAR);
            put(w,cx+3,y+1,z,Material.QUARTZ_PILLAR);
        }
        // Перегородки отделяют приёмную заявлений слева и кабинет прокурора справа.
        fill(w,x1+2,y+1,z1+7,cx-4,y+6,z2-3,Material.CALCITE);
        fill(w,cx+4,y+1,z1+7,x2-2,y+6,z2-3,Material.CALCITE);
        // Дверные проёмы из коридора в обе комнаты.
        fill(w,cx-4,y+1,cz-1,cx-4,y+3,cz+1,Material.AIR);
        fill(w,cx+4,y+1,cz-1,cx+4,y+3,cz+1,Material.AIR);
        // Комната подачи заявления: стойка приёма, место для заполнения и ящик документов.
        int left=x1+7;
        fill(w,left-3,y+1,z1+10,left+3,y+2,z1+10,Material.SMOOTH_QUARTZ);
        fill(w,left-3,y+3,z1+10,left+3,y+3,z1+10,Material.GREEN_CARPET);
        put(w,left,y+1,z1+9,Material.LECTERN);
        put(w,left+2,y+1,z1+9,Material.BARREL);
        put(w,left-2,y+1,z1+9,Material.BOOKSHELF);
        for(int z=z1+13;z<=z2-5;z+=3) {
            put(w,left,y+1,z,Material.SPRUCE_STAIRS);
            put(w,left+2,y+1,z,Material.SPRUCE_STAIRS);
        }
        // Кабинет прокурора: большой рабочий стол, кресло, книжные шкафы и зона беседы.
        int right=x2-7;
        fill(w,right-4,y+1,z1+10,right+4,y+2,z1+10,Material.DARK_OAK_PLANKS);
        fill(w,right-4,y+3,z1+10,right+4,y+3,z1+10,Material.GREEN_CARPET);
        put(w,right,y+3,z1+10,Material.LECTERN);
        put(w,right,y+1,z1+9,Material.DARK_OAK_STAIRS);
        fill(w,right-4,y+1,z2-5,right+4,y+4,z2-5,Material.BOOKSHELF);
        for(int x=right-3;x<=right+3;x+=3) {
            put(w,x,y+1,cz+2,Material.DARK_OAK_STAIRS);
            put(w,x,y+1,cz+5,Material.DARK_OAK_STAIRS);
        }
        // Свет, растения и спокойные зелёно-золотые акценты.
        for(int x=x1+4;x<=x2-4;x+=5) {
            put(w,x,y+6,cz,Material.SEA_LANTERN);
            put(w,x,y+1,z1+3,Material.FLOWER_POT);
        }
        fill(w,cx-2,y+1,z2-3,cx+2,y+1,z2-3,Material.GREEN_CONCRETE);
    }

    private void buildCourt(World w,int cx,int cz,int y,int x1,int x2,int z1,int z2) {
        // Судебный зал: возвышение судьи, столы сторон и места для посетителей.
        fill(w,cx-7,y+1,z2-6,cx+7,y+2,z2-6,Material.DARK_OAK_PLANKS);
        fill(w,cx-6,y+3,z2-6,cx+6,y+5,z2-6,Material.SPRUCE_PLANKS);
        for(int x=cx-4;x<=cx+4;x+=2) put(w,x,y+4,z2-7,Material.GOLD_BLOCK);
        fill(w,cx-3,y+1,z2-4,cx+3,y+2,z2-4,Material.DARK_OAK_PLANKS);
        fill(w,cx-3,y+1,z2-2,cx+3,y+2,z2-2,Material.DARK_OAK_PLANKS);
        put(w,cx-1,y+3,z2-4,Material.LECTERN);
        put(w,cx+1,y+3,z2-2,Material.LECTERN);
        fill(w,cx-2,y+1,cz-1,cx+2,y+1,cz+2,Material.RED_CARPET);
        // Ряды скамей для зрителей и проход по центру.
        for(int row=0;row<3;row++) {
            int z=z1+5+row*3;
            for(int x=cx-9;x<=cx+9;x++) {
                if(Math.abs(x-cx)>1) put(w,x,y+1,z,Material.DARK_OAK_STAIRS);
            }
        }
        // Колонны, весы правосудия и боковые галереи.
        for(int x:new int[]{cx-8,cx+8}) {
            fill(w,x,y+1,z1+3,x,y+7,z1+3,Material.QUARTZ_PILLAR);
            put(w,x,y+8,z1+3,Material.SEA_LANTERN);
        }
        fill(w,cx-2,y+6,z2-2,cx+2,y+6,z2-2,Material.GOLD_BLOCK);
        put(w,cx,y+7,z2-2,Material.GOLD_BLOCK);
        for(int x=cx-9;x<=cx+9;x+=3) put(w,x,y+6,cz,Material.LANTERN);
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
        if (cmd.equals("bank") || cmd.equals("вкусный") || cmd.equals("кусный") || cmd.equals("prison") || cmd.equals("court") || cmd.equals("prokuratura") || cmd.equals("прокуратура") || cmd.equals("city")) {
            if (!admin(sender)) { msg(sender,"Эта команда доступна только администраторам."); return true; }
            if (!(sender instanceof Player player)) { msg(sender,"Команду нужно выполнить в игре."); return true; }
            String id=switch(cmd) { case "bank" -> "bank"; case "вкусный","кусный" -> "food"; case "prison" -> "prison"; case "prokuratura","прокуратура" -> "prosecutor"; case "city" -> "city"; default -> "court"; };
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
