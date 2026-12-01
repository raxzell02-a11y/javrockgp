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

private boolean isHostileMob(EntityType type, org.bukkit.entity.LivingEntity entity) {
        if (entity instanceof Monster || entity instanceof Enemy) {
            return true;
        }
        switch (type) {
            case SLIME:
            case MAGMA_CUBE:
            case PHANTOM:
            case GHAST:
            case SHULKER:
            case HOGLIN:
            case ZOGLIN:
            case GUARDIAN:
            case ELDER_GUARDIAN:
            case ENDERMITE:
            case SILVERFISH:
            case RAVAGER:
            case VEX:
            case WITCH:
            case PILLAGER:
            case VINDICATOR:
            case EVOKER:
            case BLAZE:
            case CREEPER:
            case SKELETON:
            case STRAY:
            case WITHER_SKELETON:
            case ZOMBIE:
            case HUSK:
            case DROWNED:
            case ZOMBIE_VILLAGER:
            case SPIDER:
            case CAVE_SPIDER:
            case ENDERMAN:
            case PIGLIN_BRUTE:
            case WARDEN:
            case BREEZE:
                return true;
            default:
                return false;
        }
    }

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
    }

    @EventHandler
    public void onGuiClose(InventoryCloseEvent event) {
        if (event.getView().getTitle().equals(GUI_TITLE)) {
            openGuiClaimMap.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!isHostileMob(event.getEntityType(), event.getEntity())) {
            return;
        }

        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.CUSTOM || reason == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
            return;
        }

        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(event.getLocation(), true, null);
        if (claim == null) {
            return;
        }

        if (!isHostileMobAllowed(claim.getID())) {
            event.setCancelled(true);
        }
    }

    private boolean isHostileMob(EntityType type, org.bukkit.entity.LivingEntity entity) {
        if (entity instanceof Monster || entity instanceof Enemy) {
            return true;
        }
        switch (type) {
            case SLIME:
            case MAGMA_CUBE:
            case PHANTOM:
            case GHAST:
            case SHULKER:
            case HOGLIN:
            case ZOGLIN:
            case GUARDIAN:
            case ELDER_GUARDIAN:
            case ENDERMITE:
            case SILVERFISH:
            case RAVAGER:
            case VEX:
            case WITCH:
            case PILLAGER:
            case VINDICATOR:
            case EVOKER:
            case BLAZE:
            case CREEPER:
            case SKELETON:
            case STRAY:
            case WITHER_SKELETON:
            case ZOMBIE:
            case HUSK:
            case DROWNED:
            case ZOMBIE_VILLAGER:
            case SPIDER:
            case CAVE_SPIDER:
            case ENDERMAN:
            case PIGLIN_BRUTE:
            case WARDEN:
            case BREEZE:
            case BOGGED:
                return true;
            default:
                return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        Player player = event.getPlayer();
        String publicTag = getConfig().getString("sign-tag", "/public").trim();
        String privateTag = getConfig().getString("private-sign-tag", "/private").trim();

        boolean isPublicTag = false;
        boolean isPrivateTag = false;
        for (String line : event.getLines()) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (!publicTag.isEmpty() && trimmed.equalsIgnoreCase(publicTag)) {
                isPublicTag = true;
                break;
            }
            if (!privateTag.isEmpty() && trimmed.equalsIgnoreCase(privateTag)) {
                isPrivateTag = true;
                break;
            }
        }

        if (!isPublicTag && !isPrivateTag) {
            return;
        }

        if (!player.hasPermission("gppublicchest.use")) {
            event.setCancelled(true);
            player.sendMessage(msg("no-permission"));
            return;
        }

        Block signBlock = event.getBlock();
        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(signBlock.getLocation(), true, null);

        if (claim == null) {
            event.setCancelled(true);
            player.sendMessage(msg("not-in-claim"));
            return;
        }

        if (!isClaimOwner(claim, player) && !player.hasPermission("gppublicchest.admin")) {
            event.setCancelled(true);
            player.sendMessage(msg("not-claim-owner"));
            return;
        }

        if (isPublicTag) {
            int wsRadius = Math.max(1, getConfig().getInt("max-workstation-distance", 4));
            if (!hasNearbyWorkstation(signBlock.getLocation(), wsRadius)) {
                event.setCancelled(true);
                player.sendMessage(msg("no-workstation").replace("%radius%", String.valueOf(wsRadius)));
                return;
            }
        }

        int chestRadius = Math.max(1, getConfig().getInt("max-chest-distance", 3));
        Block targetChestBlock = findNearbyChest(signBlock, chestRadius);
        if (targetChestBlock == null) {
            event.setCancelled(true);
            player.sendMessage(msg("no-chest").replace("%radius%", String.valueOf(chestRadius)));
            return;
        }

        Claim chestClaim = GriefPrevention.instance.dataStore.getClaimAt(targetChestBlock.getLocation(), true, null);
        if (chestClaim == null || !chestClaim.getID().equals(claim.getID())) {
            event.setCancelled(true);
            player.sendMessage(msg("chest-not-in-claim"));
            return;
        }

        Chest chestState = (Chest) targetChestBlock.getState();
        PersistentDataContainer pdc = chestState.getPersistentDataContainer();
        UUID ownerUuid = claim.ownerID != null ? claim.ownerID : player.getUniqueId();

        if (isPublicTag) {
            pdc.remove(privateOwnerKey);
            pdc.remove(privateClaimIdKey);
            pdc.set(publicOwnerKey, PersistentDataType.STRING, ownerUuid.toString());
            pdc.set(publicClaimIdKey, PersistentDataType.LONG, claim.getID());
            chestState.update();

            event.setLine(0, ChatColor.DARK_GREEN + "[PUBLIC]");
            event.setLine(1, ChatColor.BOLD + "Chest Publik");
            event.setLine(2, ChatColor.DARK_GRAY + "Claim #" + claim.getID());
            event.setLine(3, ChatColor.GRAY + player.getName());
            player.sendMessage(msg("public-created"));
        } else {
            pdc.remove(publicOwnerKey);
            pdc.remove(publicClaimIdKey);
            pdc.set(privateOwnerKey, PersistentDataType.STRING, ownerUuid.toString());
            pdc.set(privateClaimIdKey, PersistentDataType.LONG, claim.getID());
            chestState.update();

            event.setLine(0, ChatColor.DARK_RED + "[PRIVATE]");
            event.setLine(1, ChatColor.BOLD + "Chest Privat");
            event.setLine(2, ChatColor.DARK_GRAY + "Claim #" + claim.getID());
            event.setLine(3, ChatColor.GRAY + player.getName());
            player.sendMessage(msg("private-created"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player)) {
            return;
        }
        Player player = (Player) event.getPlayer();
        InventoryHolder holder = event.getInventory().getHolder();

        Chest primaryChest = null;
        if (holder instanceof Chest) {
            primaryChest = (Chest) holder;
        } else if (holder instanceof DoubleChest) {
            DoubleChest doubleChest = (DoubleChest) holder;
            if (doubleChest.getLeftSide() instanceof Chest) {
                primaryChest = (Chest) doubleChest.getLeftSide();
            } else if (doubleChest.getRightSide() instanceof Chest) {
                primaryChest = (Chest) doubleChest.getRightSide();
            }
        }

        if (primaryChest == null) {
            return;
        }

        PersistentDataContainer pdc = primaryChest.getPersistentDataContainer();
        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(primaryChest.getLocation(), true, null);
        if (claim == null) {
            return;
        }

        String ownerName = resolveOwnerName(pdc.get(privateOwnerKey, PersistentDataType.STRING) != null
                ? pdc.get(privateOwnerKey, PersistentDataType.STRING)
                : pdc.get(publicOwnerKey, PersistentDataType.STRING));

        if (pdc.has(privateOwnerKey, PersistentDataType.STRING)) {
            if (!isClaimOwner(claim, player) && !player.hasPermission("gppublicchest.admin")) {
                event.setCancelled(true);
                player.sendMessage(msg("private-blocked").replace("%owner%", ownerName));
                return;
            }
            return;
        }

        if (pdc.has(publicOwnerKey, PersistentDataType.STRING)) {
            if (event.isCancelled()) {
                event.setCancelled(false);
            }
            player.sendMessage(msg("public-opened").replace("%owner%", ownerName));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || !(clicked.getState() instanceof Chest)) {
            return;
        }

        Player player = event.getPlayer();
        Chest chest = (Chest) clicked.getState();
        PersistentDataContainer pdc = chest.getPersistentDataContainer();
        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(clicked.getLocation(), true, null);
        if (claim == null) {
            return;
        }

        if (pdc.has(privateOwnerKey, PersistentDataType.STRING)) {
            if (!isClaimOwner(claim, player) && !player.hasPermission("gppublicchest.admin")) {
                event.setCancelled(true);
                event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                String ownerName = resolveOwnerName(pdc.get(privateOwnerKey, PersistentDataType.STRING));
                player.sendMessage(msg("private-blocked").replace("%owner%", ownerName));
            }
            return;
        }

        if (pdc.has(publicOwnerKey, PersistentDataType.STRING)) {
            if (event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) {
                event.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();

        if (block.getState() instanceof Sign) {
            Sign sign = (Sign) block.getState();
            String line0 = ChatColor.stripColor(sign.getLine(0));
            boolean isPublicSign = "[PUBLIC]".equalsIgnoreCase(line0);
            boolean isPrivateSign = "[PRIVATE]".equalsIgnoreCase(line0);

            if (isPublicSign || isPrivateSign) {
                Claim claim = GriefPrevention.instance.dataStore.getClaimAt(block.getLocation(), true, null);
                boolean isOwner = claim != null && isClaimOwner(claim, player);
                if (!isOwner && !player.hasPermission("gppublicchest.admin")) {
                    event.setCancelled(true);
                    player.sendMessage(msg("cannot-break-protected-sign"));
                    return;
                }

                int chestRadius = Math.max(1, getConfig().getInt("max-chest-distance", 3));
                Block nearbyChest = findNearbyChest(block, chestRadius);
                if (nearbyChest != null && nearbyChest.getState() instanceof Chest) {
                    Chest chest = (Chest) nearbyChest.getState();
                    PersistentDataContainer pdc = chest.getPersistentDataContainer();
                    if (isPublicSign && pdc.has(publicOwnerKey, PersistentDataType.STRING)) {
                        pdc.remove(publicOwnerKey);
                        pdc.remove(publicClaimIdKey);
                        chest.update();
                        player.sendMessage(msg("public-removed"));
                    } else if (isPrivateSign && pdc.has(privateOwnerKey, PersistentDataType.STRING)) {
                        pdc.remove(privateOwnerKey);
                        pdc.remove(privateClaimIdKey);
                        chest.update();
                        player.sendMessage(msg("private-removed"));
                    }
                }
            }
        } else if (block.getState() instanceof Chest) {
            Chest chest = (Chest) block.getState();
            PersistentDataContainer pdc = chest.getPersistentDataContainer();
            if (pdc.has(publicOwnerKey, PersistentDataType.STRING) || pdc.has(privateOwnerKey, PersistentDataType.STRING)) {
                Claim claim = GriefPrevention.instance.dataStore.getClaimAt(block.getLocation(), true, null);
                boolean isOwner = claim == null || isClaimOwner(claim, player);
                if (!isOwner && !player.hasPermission("gppublicchest.admin")) {
                    event.setCancelled(true);
                    player.sendMessage(msg("cannot-break-protected-chest"));
                }
            }
        }
    }

    private String resolveOwnerName(String ownerStr) {
        if (ownerStr != null) {
            try {
                UUID uuid = UUID.fromString(ownerStr);
                String fetchedName = Bukkit.getOfflinePlayer(uuid).getName();
                if (fetchedName != null) {
                    return fetchedName;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return "Pemilik";
    }

    private boolean isClaimOwner(Claim claim, Player player) {
        if (claim == null) {
            return false;
        }
        if (claim.ownerID == null) {
            return player.hasPermission("griefprevention.adminclaims");
        }
        return claim.ownerID.equals(player.getUniqueId());
    }

    private boolean hasNearbyWorkstation(Location center, int radius) {
        Set<Material> workstations = getWorkstationMaterials();
        int minX = center.getBlockX() - radius;
        int maxX = center.getBlockX() + radius;
        int minY = center.getBlockY() - radius;
        int maxY = center.getBlockY() + radius;
        int minZ = center.getBlockZ() - radius;
        int maxZ = center.getBlockZ() + radius;

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Material type = center.getWorld().getBlockAt(x, y, z).getType();
                    if (workstations.contains(type)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Block findNearbyChest(Block signBlock, int radius) {
        BlockData data = signBlock.getBlockData();
        if (data instanceof WallSign) {
            WallSign wallSign = (WallSign) data;
            Block attached = signBlock.getRelative(wallSign.getFacing().getOppositeFace());
            if (isChestBlock(attached)) {
                return attached;
            }
        }

        Block below = signBlock.getRelative(0, -1, 0);
        if (isChestBlock(below)) {
            return below;
        }

        Location center = signBlock.getLocation();
        Block closest = null;
        double closestDistSq = Double.MAX_VALUE;

        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    Block candidate = center.getWorld().getBlockAt(
                            center.getBlockX() + x,
                            center.getBlockY() + y,
                            center.getBlockZ() + z
                    );
                    if (isChestBlock(candidate)) {
                        double distSq = candidate.getLocation().distanceSquared(center);
                        if (distSq < closestDistSq) {
                            closestDistSq = distSq;
                            closest = candidate;
                        }
                    }
                }
            }
        }
        return closest;
    }

    private boolean isChestBlock(Block block) {
        if (block == null) {
            return false;
        }
        return block.getType() == Material.CHEST || block.getType() == Material.TRAPPED_CHEST;
    }

    private Set<Material> getWorkstationMaterials() {
        Set<Material> set = new HashSet<>();
        FileConfiguration cfg = getConfig();
        List<String> list = cfg.getStringList("workstations");
        for (String name : list) {
            if (name != null && !name.isBlank()) {
                Material mat = Material.matchMaterial(name.trim().toUpperCase());
                if (mat != null) {
                    set.add(mat);
                }
            }
        }
        if (set.isEmpty()) {
            set.add(Material.CRAFTING_TABLE);
            set.add(Material.STONECUTTER);
            set.add(Material.SMITHING_TABLE);
        }
        return set;
    }

    private String msg(String path) {
        String raw = getConfig().getString("messages." + path, "");
        return ChatColor.translateAlternateColorCodes('&', raw);
    }
}
