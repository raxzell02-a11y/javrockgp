package com.example.gppublicchest;

import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class GPPublicChest extends JavaPlugin implements Listener, TabCompleter {

    private static final String GUI_TITLE = ChatColor.DARK_AQUA + "Pengaturan Claim Land";

    private NamespacedKey publicOwnerKey;
    private NamespacedKey publicClaimIdKey;
    private NamespacedKey privateOwnerKey;
    private NamespacedKey privateClaimIdKey;

    private File claimDataFile;
    private FileConfiguration claimDataConfig;
    private final Map<Long, Boolean> claimMobSpawnMap = new HashMap<>();
    private final Map<UUID, Long> openGuiClaimMap = new HashMap<>();

    @Override
    public void onEnable() {
        if (Bukkit.getPluginManager().getPlugin("GriefPrevention") == null) {
            getLogger().severe("GriefPrevention tidak ditemukan! Plugin GPPublicChest dinonaktifkan.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        loadClaimData();

        this.publicOwnerKey = new NamespacedKey(this, "public_owner");
        this.publicClaimIdKey = new NamespacedKey(this, "public_claim_id");
        this.privateOwnerKey = new NamespacedKey(this, "private_owner");
        this.privateClaimIdKey = new NamespacedKey(this, "private_claim_id");

        if (getCommand("land") != null) {
            getCommand("land").setExecutor(this);
            getCommand("land").setTabCompleter(this);
        }

        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("GPPublicChest v1.1.0 berhasil diaktifkan dan terhubung dengan GriefPrevention!");
    }

    @Override
    public void onDisable() {
        saveClaimData();
        openGuiClaimMap.clear();
        getLogger().info("GPPublicChest dinonaktifkan.");
    }

    private void loadClaimData() {
        claimMobSpawnMap.clear();
        claimDataFile = new File(getDataFolder(), "claims.yml");
        if (!claimDataFile.exists()) {
            try {
                getDataFolder().mkdirs();
                claimDataFile.createNewFile();
            } catch (IOException e) {
                getLogger().warning("Gagal membuat claims.yml: " + e.getMessage());
            }
        }
        claimDataConfig = YamlConfiguration.loadConfiguration(claimDataFile);
        if (claimDataConfig.isConfigurationSection("mob-spawn")) {
            for (String key : claimDataConfig.getConfigurationSection("mob-spawn").getKeys(false)) {
                try {
                    long claimId = Long.parseLong(key);
                    boolean allowed = claimDataConfig.getBoolean("mob-spawn." + key, true);
                    claimMobSpawnMap.put(claimId, allowed);
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private void saveClaimData() {
        if (claimDataConfig == null || claimDataFile == null) {
            return;
        }
        claimDataConfig.set("mob-spawn", null);
        for (Map.Entry<Long, Boolean> entry : claimMobSpawnMap.entrySet()) {
            claimDataConfig.set("mob-spawn." + entry.getKey(), entry.getValue());
        }
        try {
            claimDataConfig.save(claimDataFile);
        } catch (IOException e) {
            getLogger().warning("Gagal menyimpan claims.yml: " + e.getMessage());
        }
    }

    public boolean isHostileMobAllowed(long claimId) {
        return claimMobSpawnMap.getOrDefault(claimId, true);
    }

    public void setHostileMobAllowed(long claimId, boolean allowed) {
        claimMobSpawnMap.put(claimId, allowed);
        saveClaimData();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("land")) {
            return false;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(msg("not-player"));
            return true;
        }

        Player player = (Player) sender;
        if (!player.hasPermission("gppublicchest.use")) {
            player.sendMessage(msg("no-permission"));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(msg("land-usage"));
            return true;
        }

        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(player.getLocation(), true, null);
        if (claim == null) {
            player.sendMessage(msg("not-in-claim"));
            return true;
        }

        if (!isClaimOwner(claim, player) && !player.hasPermission("gppublicchest.admin")) {
            player.sendMessage(msg("not-claim-owner"));
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("setting") || sub.equals("settings")) {
            openLandSettingsGui(player, claim);
            return true;
        }

        if (sub.equals("mob")) {
            if (args.length < 2) {
                player.sendMessage(msg("land-usage"));
                return true;
            }
            String val = args[1].toLowerCase();
            if (!val.equals("true") && !val.equals("false")) {
                player.sendMessage(msg("land-usage"));
                return true;
            }
            boolean allowed = Boolean.parseBoolean(val);
            setHostileMobAllowed(claim.getID(), allowed);
            player.sendMessage(msg("mob-spawn-updated")
                    .replace("%claim_id%", String.valueOf(claim.getID()))
                    .replace("%state%", allowed ? "TRUE (Aktif)" : "FALSE (Nonaktif)"));
            return true;
        }

        player.sendMessage(msg("land-usage"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("land")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            List<String> options = Arrays.asList("mob", "setting");
            List<String> result = new ArrayList<>();
            for (String opt : options) {
                if (opt.startsWith(args[0].toLowerCase())) {
                    result.add(opt);
                }
            }
            return result;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("mob")) {
            List<String> bools = Arrays.asList("true", "false");
            List<String> result = new ArrayList<>();
            for (String b : bools) {
                if (b.startsWith(args[1].toLowerCase())) {
                    result.add(b);
                }
            }
            return result;
        }
        return Collections.emptyList();
    }

    private void openLandSettingsGui(Player player, Claim claim) {
        Inventory gui = Bukkit.createInventory(null, 27, GUI_TITLE);

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.setDisplayName(" ");
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < gui.getSize(); i++) {
            gui.setItem(i, filler);
        }

        boolean mobAllowed = isHostileMobAllowed(claim.getID());
        ItemStack mobItem = new ItemStack(mobAllowed ? Material.ZOMBIE_HEAD : Material.BARRIER);
        ItemMeta mobMeta = mobItem.getItemMeta();
        if (mobMeta != null) {
            mobMeta.setDisplayName(ChatColor.GOLD + "Spawn Mob Jahat (Hostile Mob)");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Claim ID: " + ChatColor.WHITE + "#" + claim.getID());
            lore.add(ChatColor.GRAY + "Status saat ini: " + (mobAllowed ? ChatColor.GREEN + "TRUE (Aktif)" : ChatColor.RED + "FALSE (Nonaktif)"));
            lore.add("");
            lore.add(ChatColor.YELLOW + "Klik untuk mengubah status spawn mob jahat.");
            mobMeta.setLore(lore);
            mobItem.setItemMeta(mobMeta);
        }
        gui.setItem(11, mobItem);

        ItemStack infoItem = new ItemStack(Material.OAK_SIGN);
        ItemMeta infoMeta = infoItem.getItemMeta();
        if (infoMeta != null) {
            infoMeta.setDisplayName(ChatColor.AQUA + "Info Sign Chest Claim");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Tulis " + ChatColor.GREEN + getConfig().getString("sign-tag", "/public")
                    + ChatColor.GRAY + " di dekat workstation");
            lore.add(ChatColor.GRAY + "untuk membuka chest ke semua pemain.");
            lore.add(ChatColor.GRAY + "Tulis " + ChatColor.RED + getConfig().getString("private-sign-tag", "/private")
                    + ChatColor.GRAY + " pada chest");
            lore.add(ChatColor.GRAY + "agar hanya pemilik claim yang bisa buka.");
            infoMeta.setLore(lore);
            infoItem.setItemMeta(infoMeta);
        }
        gui.setItem(15, infoItem);

        openGuiClaimMap.put(player.getUniqueId(), claim.getID());
        player.openInventory(gui);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGuiClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(GUI_TITLE)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }
        Player player = (Player) event.getWhoClicked();

        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        if (event.getSlot() == 11) {
            Long claimId = openGuiClaimMap.get(player.getUniqueId());
            if (claimId == null) {
                player.closeInventory();
                return;
            }
            Claim claim = GriefPrevention.instance.dataStore.getClaim(claimId);
            if (claim == null || (!isClaimOwner(claim, player) && !player.hasPermission("gppublicchest.admin"))) {
                player.closeInventory();
                player.sendMessage(msg("not-claim-owner"));
                return;
            }

            boolean nextState = !isHostileMobAllowed(claimId);
            setHostileMobAllowed(claimId, nextState);
            player.sendMessage(msg("mob-spawn-updated")
                    .replace("%claim_id%", String.valueOf(claimId))
                    .replace("%state%", nextState ? "TRUE (Aktif)" : "FALSE (Nonaktif)"));
            openLandSettingsGui(player, claim);
        }
