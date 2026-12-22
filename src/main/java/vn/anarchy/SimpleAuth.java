```java
package vn.anarchy;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public class SimpleAuth extends JavaPlugin implements Listener {
    private final Set<UUID> loggedIn = new HashSet<>();
    private File usersFile;
    private FileConfiguration usersConfig;
    private File cacheFile;
    private FileConfiguration cacheConfig;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();

        usersFile = new File(getDataFolder(), "users.yml");
        if (!usersFile.exists()) {
            try { usersFile.createNewFile(); } catch (IOException ignored) {}
        }
        usersConfig = YamlConfiguration.loadConfiguration(usersFile);

        cacheFile = new File(getDataFolder(), "cache.yml");
        if (!cacheFile.exists()) {
            try { cacheFile.createNewFile(); } catch (IOException ignored) {}
        }
        cacheConfig = YamlConfiguration.loadConfiguration(cacheFile);

        Bukkit.getPluginManager().registerEvents(this, this);

        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!isLoggedIn(p)) {
                        String key = p.getName().toLowerCase();
                        p.sendMessage(usersConfig.contains("users." + key + ".password")
                                ? "§e§l[SimpleAuth] §fVui lòng đăng nhập: §a/login <mật_khẩu>"
                                : "§e§l[SimpleAuth] §fVui lòng đăng ký: §a/register <mật_khẩu> <nhập_lại>");
                    }
                }
            }
        }.runTaskTimer(this, 60L, 60L);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isLoggedIn(p)) restorePlayerData(p);
        }
        saveCache();
    }

    private void saveUsers() {
        try { usersConfig.save(usersFile); } catch (IOException e) { e.printStackTrace(); }
    }

    private void saveCache() {
        try { cacheConfig.save(cacheFile); } catch (IOException e) { e.printStackTrace(); }
    }

    private boolean isLoggedIn(Player p) {
        return loggedIn.contains(p.getUniqueId());
    }

    private Location getBedrockBox(World w) {
        int bx = 0, by = -63, bz = 0;
        for (int x = bx - 2; x <= bx + 2; x++) {
            for (int y = by - 1; y <= by + 3; y++) {
                for (int z = bz - 2; z <= bz + 2; z++) {
                    boolean wall = (x == bx - 2 || x == bx + 2 || y == by - 1 || y == by + 3 || z == bz - 2 || z == bz + 2);
                    w.getBlockAt(x, y, z).setType(wall ? Material.BEDROCK : Material.AIR, false);
                }
            }
        }
        return new Location(w, bx + 0.5, by, bz + 0.5);
    }

    @SuppressWarnings("unchecked")
    private void restorePlayerData(Player p) {
        String id = p.getUniqueId().toString();
        if (!cacheConfig.contains(id)) return;

        List<ItemStack> invList = (List<ItemStack>) cacheConfig.getList(id + ".inventory");
        if (invList != null) {
            p.getInventory().setContents(invList.toArray(new ItemStack[0]));
        }

        Location old = cacheConfig.getLocation(id + ".location");
        if (old != null && old.getWorld() != null) {
            p.teleport(old);
        }

        cacheConfig.set(id, null);
        saveCache();
    }

    private String hash(String pass) {
        try {
            byte[] b = MessageDigest.getInstance("SHA-256").digest(pass.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) { return pass; }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLocation(PlayerSpawnLocationEvent e) {
        Player p = e.getPlayer();
        String id = p.getUniqueId().toString();
        loggedIn.remove(p.getUniqueId());

        if (!cacheConfig.contains(id + ".location")) {
            cacheConfig.set(id + ".location", e.getSpawnLocation().clone());
            saveCache();
        }
        e.setSpawnLocation(getBedrockBox(Bukkit.getWorlds().get(0)));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String id = p.getUniqueId().toString();

        if (!cacheConfig.contains(id + ".inventory")) {
            cacheConfig.set(id + ".inventory", Arrays.asList(p.getInventory().getContents()));
            saveCache();
        }
        p.getInventory().clear();

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(p)) {
                p.hidePlayer(this, other);
                other.hidePlayer(this, p);
            }
        }

        String key = p.getName().toLowerCase();
        p.sendMessage(usersConfig.contains("users." + key + ".password")
                ? "§a§l[SimpleAuth] §fGõ §e/login <mật_khẩu> §fđể mở khóa túi đồ và quay về vị trí cũ."
                : "§a§l[SimpleAuth] §fGõ §e/register <mật_khẩu> <nhập_lại> §fđể vào chơi.");

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline() && !isLoggedIn(p)) {
                    restorePlayerData(p);
                    p.kick(Component.text("§cHết thời gian đăng nhập (60 giây)!"));
                }
            }
        }.runTaskLater(this, 1200L);
    }

    private void showPlayerToAll(Player p) {
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(p) && isLoggedIn(other)) {
                p.showPlayer(this, other);
                other.showPlayer(this, p);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!isLoggedIn(p)) restorePlayerData(p);
        loggedIn.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent e) {
        if (!isLoggedIn(e.getPlayer()) && e.hasChangedPosition()) e.setTo(e.getFrom());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        if (!isLoggedIn(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCmd(PlayerCommandPreprocessEvent e) {
        if (!isLoggedIn(e.getPlayer()) && !e.getMessage().split(" ")[0].toLowerCase().matches("^/(login|l|register|reg)$")) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cVui lòng §e/login §choặc §e/register §ctrước!");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) { if (!isLoggedIn(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) { if (!isLoggedIn(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) { if (!isLoggedIn(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) { if (!isLoggedIn(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && !isLoggedIn(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInv(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && !isLoggedIn(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && !isLoggedIn(p)) e.setCancelled(true);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase();

        if (cmd.equals("authreset")) {
            if (!sender.isOp() || args.length < 1) return true;
            usersConfig.set("users." + args[0].toLowerCase(), null);
            saveUsers();
            sender.sendMessage("§a§l[SimpleAuth] §fĐã xóa mật khẩu của §e" + args[0]);
            return true;
        }

        if (!(sender instanceof Player p)) return true;
        String key = p.getName().toLowerCase();

        if (cmd.equals("register")) {
            if (isLoggedIn(p) || usersConfig.contains("users." + key + ".password")) {
                p.sendMessage("§cTài khoản đã đăng ký! Dùng §e/login");
                return true;
            }

            if (args.length < 2) {
                p.sendMessage("§eDùng: §f/register <mật_khẩu> <nhập_lại>");
                return true;
            }

            if (args[0].length() < 4) {
                p.sendMessage("§cMật khẩu tối thiểu 4 ký tự!");
                return true;
            }

            if (!args[0].equals(args[1])) {
                p.sendMessage("§cHai mật khẩu không khớp!");
                return true;
            }

            usersConfig.set("users." + key + ".password", hash(args[0]));
            saveUsers();
            loggedIn.add(p.getUniqueId());
            restorePlayerData(p);
            showPlayerToAll(p);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.3f);
            p.sendMessage("§a§l[SimpleAuth] §fĐăng ký thành công! Đã mở khóa đồ và quay về vị trí cũ.");
            return true;
        }

        if (cmd.equals("login")) {
            if (isLoggedIn(p)) {
                p.sendMessage("§eBạn đã đăng nhập rồi!");
                return true;
            }

            if (!usersConfig.contains("users." + key + ".password")) {
                p.sendMessage("§cChưa đăng ký! Dùng §e/register");
                return true;
            }

            if (args.length < 1 || !hash(args[0]).equals(usersConfig.getString("users." + key + ".password"))) {
                p.sendMessage("§c§lSai mật khẩu!");
                return true;
            }

            loggedIn.add(p.getUniqueId());
            restorePlayerData(p);
            showPlayerToAll(p);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
            p.sendMessage("§a§l[SimpleAuth] §fĐăng nhập thành công! Đã mở khóa đồ và quay về vị trí cũ.");
            return true;
        }

        if (cmd.equals("changepassword")) {
            if (!isLoggedIn(p) || args.length < 2) {
                p.sendMessage("§eDùng: §f/changepassword <cũ> <mới>");
                return true;
            }

            if (!hash(args[0]).equals(usersConfig.getString("users." + key + ".password"))) {
                p.sendMessage("§cMật khẩu cũ sai!");
                return true;
            }

            if (args[1].length() < 4) {
                p.sendMessage("§cMật khẩu mới tối thiểu 4 ký tự!");
                return true;
            }

            usersConfig.set("users." + key + ".password", hash(args[1]));
            saveUsers();
            p.sendMessage("§a§l[SimpleAuth] §fĐổi mật khẩu thành công!");
            return true;
        }

        return false;
    }
}
```
