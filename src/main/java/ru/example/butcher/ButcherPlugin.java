package ru.example.butcher;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class ButcherPlugin extends JavaPlugin implements Listener {

    private final Random random = new Random();

    private final Set<UUID> butchers = new HashSet<UUID>();
    private final Set<UUID> permanentlyDead = new HashSet<UUID>();

    private final Map<UUID, Long> nextEpisode = new HashMap<UUID, Long>();
    private final Map<UUID, Long> frozenUntil = new HashMap<UUID, Long>();
    private final Map<UUID, Location> frozenLocation = new HashMap<UUID, Location>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSavedLists();

        getServer().getPluginManager().registerEvents(this, this);

        getCommand("butcherid").setExecutor(this);
        getCommand("butchergive").setExecutor(this);
        getCommand("butchercoords").setExecutor(this);

        // Раз в секунду проверяем приступы, заморозку и расстояние до Члика.
        new BukkitRunnable() {
            @Override
            public void run() {
                tickPlugin();
            }
        }.runTaskTimer(this, 20L, 20L);

        getLogger().info("ButcherPlugin включён.");
    }

    private void loadSavedLists() {
        for (String value : getConfig().getStringList("butchers")) {
            try {
                butchers.add(UUID.fromString(value));
            } catch (IllegalArgumentException ignored) {
                getLogger().warning("Некорректный UUID в списке butchers: " + value);
            }
        }

        for (String value : getConfig().getStringList("permadead")) {
            try {
                permanentlyDead.add(UUID.fromString(value));
            } catch (IllegalArgumentException ignored) {
                getLogger().warning("Некорректный UUID в списке permadead: " + value);
            }
        }
    }

    private void saveLists() {
        List<String> butcherList = new ArrayList<String>();
        for (UUID uuid : butchers) {
            butcherList.add(uuid.toString());
        }

        List<String> deadList = new ArrayList<String>();
        for (UUID uuid : permanentlyDead) {
            deadList.add(uuid.toString());
        }

        getConfig().set("butchers", butcherList);
        getConfig().set("permadead", deadList);
        saveConfig();
    }

    private boolean isButcher(Player player) {
        return butchers.contains(player.getUniqueId());
    }

    private boolean isChlik(Player player) {
        return player.getName().equalsIgnoreCase(
                getConfig().getString("chlik-name", "228Chlik")
        );
    }

    private boolean isTor(Player player) {
        return player.getName().equalsIgnoreCase(
                getConfig().getString("tor-name", "piska098tr")
        );
    }

    private Player findChlik() {
        String name = getConfig().getString("chlik-name", "228Chlik");

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().equalsIgnoreCase(name)) {
                return player;
            }
        }

        return null;
    }

    private ItemStack createCrowbar() {
        ItemStack item = new ItemStack(Material.IRON_HOE);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(ChatColor.YELLOW + "" + ChatColor.BOLD + "Монтировка");
        meta.setLore(Collections.singletonList(
                ChatColor.DARK_GRAY + "Инструмент Бутчера"
        ));
        meta.spigot().setUnbreakable(true);

        item.setItemMeta(meta);

        item.addUnsafeEnchantment(Enchantment.DIG_SPEED, 4);  // Эффективность IV
        item.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 8); // Острота VIII

        return item;
    }

    private boolean isCrowbar(ItemStack item) {
        if (item == null || item.getType() != Material.IRON_HOE) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        return meta != null
                && meta.hasDisplayName()
                && (ChatColor.YELLOW + "" + ChatColor.BOLD + "Монтировка")
                .equals(meta.getDisplayName());
    }

    private void giveCrowbarIfMissing(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isCrowbar(item)) {
                return;
            }
        }

        HashMap<Integer, ItemStack> leftover =
                player.getInventory().addItem(createCrowbar());

        for (ItemStack item : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
    }

    private void applyButcherSetup(Player player) {
        if (!isButcher(player)) {
            return;
        }

        // 28 единиц здоровья = 14 сердечек.
        player.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(28.0);

        if (player.getHealth() > 28.0) {
            player.setHealth(28.0);
        }

        giveCrowbarIfMissing(player);

        if (!nextEpisode.containsKey(player.getUniqueId())) {
            scheduleNextEpisode(player);
        }
    }

    private void scheduleNextEpisode(Player player) {
        // Случайный перерыв от 180 до 1200 секунд включительно:
        // от 3 минут до 20 минут.
        int seconds = 180 + random.nextInt(1021);

        nextEpisode.put(
                player.getUniqueId(),
                System.currentTimeMillis() + seconds * 1000L
        );
    }

    private void tickPlugin() {
        long now = System.currentTimeMillis();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();

            if (isButcher(player)) {
                applyButcherSetup(player);

                if (now >= nextEpisode.getOrDefault(uuid, Long.MAX_VALUE)) {
                    startEpisode(player);
                    scheduleNextEpisode(player);
                }

                // Спешка II, пока в руке именно монтировка.
                if (isCrowbar(player.getItemInHand())) {
                    player.addPotionEffect(
                            new PotionEffect(
                                    PotionEffectType.FAST_DIGGING,
                                    40,
                                    1,
                                    true,
                                    false
                            ),
                            true
                    );
                }
            }

            if (frozenUntil.containsKey(uuid)
                    && now >= frozenUntil.get(uuid)) {
                frozenUntil.remove(uuid);
                frozenLocation.remove(uuid);
            }
        }

        updateChlikGlow();
    }

    private void startEpisode(Player player) {
        UUID uuid = player.getUniqueId();

        // Редкий мега-приступ: примерно один шанс из ста.
        boolean mega = random.nextInt(100) == 0;

        if (mega) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.POISON, 1200, 1, true, true
            ), true);
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.BLINDNESS, 1200, 0, true, true
            ), true);
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.CONFUSION, 1200, 1, true, true
            ), true);

            frozenLocation.put(uuid, player.getLocation().clone());
            frozenUntil.put(uuid, System.currentTimeMillis() + 60000L);

            player.sendMessage(ChatColor.DARK_RED
                    + "МЕГА-ПРИСТУП! Ты обездвижен на минуту.");
            return;
        }

        // Обычный приступ: случайный набор эффектов и случайная длительность.
        int duration = (5 + random.nextInt(16)) * 20;
        int amplifier = random.nextInt(2);
        int type = random.nextInt(3);

        if (type == 0 || type == 2) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.CONFUSION,
                    duration,
                    amplifier,
                    true,
                    true
            ), true);
        }

        if (type == 1 || type == 2) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.BLINDNESS,
                    duration,
                    0,
                    true,
                    true
            ), true);
        }
    }

    private void updateChlikGlow() {
        Player chlik = findChlik();

        if (chlik == null) {
            return;
        }

        boolean butcherNearby = false;

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isButcher(player)) {
                continue;
            }

            if (!player.getWorld().equals(chlik.getWorld())) {
                continue;
            }

            if (player.getLocation().distanceSquared(chlik.getLocation()) <= 50 * 50) {
                butcherNearby = true;
                break;
            }
        }

        if (butcherNearby) {
            // В Bukkit 1.12.2 эффект свечения будет виден всем игрокам.
            chlik.addPotionEffect(new PotionEffect(
                    PotionEffectType.GLOWING,
                    40,
                    0,
                    true,
                    false
            ), true);
        } else {
            chlik.removePotionEffect(PotionEffectType.GLOWING);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();

        if (permanentlyDead.contains(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(this, new Runnable() {
                @Override
                public void run() {
                    player.setGameMode(GameMode.SPECTATOR);
                }
            }, 1L);
            return;
        }

        applyButcherSetup(player);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();

        if (!frozenUntil.containsKey(uuid)) {
            return;
        }

        Location locked = frozenLocation.get(uuid);
        if (locked == null) {
            return;
        }

        Location to = event.getTo();

        if (to != null && (
                to.getX() != event.getFrom().getX()
                        || to.getY() != event.getFrom().getY()
                        || to.getZ() != event.getFrom().getZ()
        )) {
            event.setTo(event.getFrom());
        }
    }

    private Player getPlayerAttacker(org.bukkit.entity.Entity entity) {
        if (entity instanceof Player) {
            return (Player) entity;
        }

        if (entity instanceof Projectile) {
            Projectile projectile = (Projectile) entity;

            if (projectile.getShooter() instanceof Player) {
                return (Player) projectile.getShooter();
            }
        }

        return null;
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            return;
        }

        Player victim = (Player) event.getEntity();
        Player attacker = getPlayerAttacker(event.getDamager());

        if (attacker == null) {
            return;
        }

        // Бутчера могут атаковать только Члик и Тор.
        if (isButcher(victim) && !isChlik(attacker) && !isTor(attacker)) {
            event.setCancelled(true);
            attacker.sendMessage(ChatColor.RED
                    + "Только Члик и Тор могут навредить Бутчеру");
            return;
        }

        // Бутчер может атаковать только Члика и Тора.
        if (isButcher(attacker) && !isChlik(victim) && !isTor(victim)) {
            event.setCancelled(true);
            attacker.sendMessage(ChatColor.RED
                    + "Бутчер может атаковать только Члика и Тора.");
            return;
        }

        // Устанавливаем 10 единиц урона только при прямом ударе монтировкой.
        // Без брони это 5 сердечек. Броня и защитные эффекты могут уменьшить урон.
        if (!event.isCancelled()
                && event.getDamager() instanceof Player
                && isButcher(attacker)
                && isCrowbar(attacker.getItemInHand())) {
            event.setDamage(10.0);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (killer == null) {
            return;
        }

        boolean chlikKilledByButcher = isChlik(victim) && isButcher(killer);
        boolean butcherKilledByChlik = isButcher(victim) && isChlik(killer);

        if (chlikKilledByButcher || butcherKilledByChlik) {
            permanentlyDead.add(victim.getUniqueId());
            saveLists();

            Bukkit.broadcastMessage(ChatColor.DARK_RED
                    + victim.getName()
                    + " погиб навсегда.");
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        final Player player = event.getPlayer();

        if (permanentlyDead.contains(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(this, new Runnable() {
                @Override
                public void run() {
                    player.setGameMode(GameMode.SPECTATOR);
                }
            }, 1L);
        }
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        String commandName = command.getName().toLowerCase();

        if (commandName.equals("butcherid")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Эта команда доступна только игроку.");
                return true;
            }

            Player player = (Player) sender;
            player.sendMessage(ChatColor.YELLOW
                    + "Твой UUID: "
                    + ChatColor.WHITE
                    + player.getUniqueId());
            return true;
        }

        if (commandName.equals("butchergive")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Эта команда доступна только игроку.");
                return true;
            }

            Player player = (Player) sender;
            String uuid = player.getUniqueId().toString();

            List<String> allowed =
                    getConfig().getStringList("allowed-butcher-uuids");

            if (!allowed.contains(uuid)) {
                player.sendMessage(ChatColor.RED
                        + "Твой UUID не добавлен администратором в конфиг.");
                return true;
            }

            butchers.add(player.getUniqueId());
            saveLists();
            applyButcherSetup(player);

            player.sendMessage(ChatColor.YELLOW
                    + "Ты стал Бутчером. Монтировка уже у тебя.");
            return true;
        }

        if (commandName.equals("butchercoords")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Эта команда доступна только игроку.");
                return true;
            }

            Player player = (Player) sender;

            if (!isButcher(player)) {
                player.sendMessage(ChatColor.RED
                        + "Команда доступна только Бутчеру.");
                return true;
            }

            Player chlik = findChlik();

            if (chlik == null) {
                player.sendMessage(ChatColor.RED
                        + "Члик сейчас не в сети — координаты недоступны.");
                return true;
            }

            Location location = chlik.getLocation();

            player.sendMessage(ChatColor.YELLOW
                    + "Координаты Члика: "
                    + ChatColor.WHITE
                    + location.getWorld().getName()
                    + " X=" + location.getBlockX()
                    + " Y=" + location.getBlockY()
                    + " Z=" + location.getBlockZ());

            return true;
        }

        return false;
    }
}
