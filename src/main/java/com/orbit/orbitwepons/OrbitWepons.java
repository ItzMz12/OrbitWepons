package com.orbit.orbitwepons;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class OrbitWepons extends JavaPlugin implements Listener {

    private NamespacedKey idKey;
    private final Map<UUID, Map<Weapon, Long>> cooldowns = new HashMap<>();

    public enum Weapon {
        SOLAR_BLADE("solar_blade", "Solar Blade", Material.DIAMOND_SWORD, 1001, ChatColor.GOLD,
                Material.GOLD_BLOCK, Material.NETHER_STAR,
                "Solar Flare", "Blinds nearby enemies and gives you Speed II.", 25),

        VOID_SCYTHE("void_scythe", "Void Scythe", Material.NETHERITE_HOE, 1002, ChatColor.DARK_PURPLE,
                Material.OBSIDIAN, Material.ENDER_PEARL,
                "Void Pull", "Yanks nearby enemies toward you and slows them.", 20),

        THUNDER_HAMMER("thunder_hammer", "Thunder Hammer", Material.NETHERITE_AXE, 1003, ChatColor.AQUA,
                Material.COPPER_BLOCK, Material.LIGHTNING_ROD,
                "Storm Call", "Calls lightning down on whatever you aim at.", 15),

        FROST_BOW("frost_bow", "Frost Bow", Material.BOW, 1004, ChatColor.BLUE,
                Material.PACKED_ICE, Material.FEATHER,
                "Glacial Snare", "Freezes your target, heavily slowing and weakening them.", 12),

        EMBER_STAFF("ember_staff", "Ember Staff", Material.BLAZE_ROD, 1005, ChatColor.RED,
                Material.MAGMA_BLOCK, Material.BLAZE_POWDER,
                "Ember Nova", "Sets nearby enemies on fire and knocks them back.", 12);

        final String id;
        final String displayName;
        final Material base;
        final int modelData;
        final ChatColor color;
        final Material ingredientA;
        final Material ingredientB;
        final String abilityName;
        final String abilityDesc;
        final int cooldown;

        Weapon(String id, String displayName, Material base, int modelData, ChatColor color,
               Material ingredientA, Material ingredientB,
               String abilityName, String abilityDesc, int cooldown) {
            this.id = id;
            this.displayName = displayName;
            this.base = base;
            this.modelData = modelData;
            this.color = color;
            this.ingredientA = ingredientA;
            this.ingredientB = ingredientB;
            this.abilityName = abilityName;
            this.abilityDesc = abilityDesc;
            this.cooldown = cooldown;
        }

        public ItemStack create(NamespacedKey idKey) {
            ItemStack item = new ItemStack(base);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(color + "" + ChatColor.BOLD + displayName);
            meta.setLore(List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.YELLOW + abilityName,
                    ChatColor.GRAY + abilityDesc,
                    ChatColor.GRAY + "Right-click to use (" + cooldown + "s cooldown)",
                    "",
                    ChatColor.DARK_PURPLE + "Forged once. Never again."));
            meta.setItemModel(new NamespacedKey("orbitwepons", id));
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
            item.setItemMeta(meta);
            return item;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        idKey = new NamespacedKey(this, "weapon_id");
        getServer().getPluginManager().registerEvents(this, this);

        for (Weapon w : Weapon.values()) {
            ShapedRecipe recipe = new ShapedRecipe(new NamespacedKey(this, w.id), w.create(idKey));
            recipe.shape("ABA", " S ", " S ");
            recipe.setIngredient('A', w.ingredientA);
            recipe.setIngredient('B', w.ingredientB);
            recipe.setIngredient('S', Material.STICK);
            Bukkit.addRecipe(recipe);
        }
        getLogger().info("OrbitWepons enabled with " + Weapon.values().length + " weapons.");
    }

    private Weapon getWeapon(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        if (id == null) return null;
        for (Weapon w : Weapon.values()) {
            if (w.id.equals(id)) return w;
        }
        return null;
    }

    private List<LivingEntity> nearbyEnemies(Player p, double radius) {
        List<LivingEntity> list = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(radius, radius, radius)) {
            if (e instanceof LivingEntity le) list.add(le);
        }
        return list;
    }

    // ---------- Forging (craft once, with a ritual) ----------

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        Weapon w = getWeapon(e.getRecipe().getResult());
        if (w == null) return;
        if (!(e.getWhoClicked() instanceof Player player)) return;

        if (getConfig().getBoolean("forged." + w.id)) {
            e.setCancelled(true);
            player.sendMessage(ChatColor.RED + "The " + w.displayName + " has already been forged. It can never be made again.");
            return;
        }

        getConfig().set("forged." + w.id, true);
        saveConfig();
        startRitual(player, w);
    }

    private void startRitual(Player player, Weapon w) {
        Bukkit.broadcastMessage(ChatColor.GOLD + player.getName() + ChatColor.YELLOW
                + " has begun the ritual to forge the " + w.color + w.displayName + ChatColor.YELLOW + "!");

        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }

                Location center = player.getLocation();
                World world = center.getWorld();

                // Spinning, rising particle circle around the player
                double angle = tick * 0.35;
                double radius = 2.0 - (tick / 100.0) * 1.2;
                for (int i = 0; i < 2; i++) {
                    double a = angle + i * Math.PI;
                    double y = 0.1 + ((tick % 40) / 40.0) * 2.0;
                    Location p = center.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius);
                    world.spawnParticle(Particle.ENCHANT, p, 3, 0.05, 0.05, 0.05, 0.1);
                    world.spawnParticle(Particle.END_ROD, p, 1, 0, 0, 0, 0);
                }

                if (tick == 0) {
                    player.sendTitle(ChatColor.GOLD + "Forging...", w.color + w.displayName, 10, 40, 10);
                }

                if (tick > 0 && tick < 100 && tick % 20 == 0) {
                    int count = (100 - tick) / 20; // 4, 3, 2, 1
                    player.sendTitle(ChatColor.YELLOW + String.valueOf(count), "", 0, 20, 5);
                    player.playSound(center, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.8f + count * 0.2f);
                }

                if (tick >= 100) {
                    world.strikeLightningEffect(center);
                    world.spawnParticle(Particle.EXPLOSION, center.clone().add(0, 1, 0), 1);
                    player.sendTitle(w.color + "" + ChatColor.BOLD + w.displayName,
                            ChatColor.GRAY + w.abilityName + " awakened", 10, 60, 20);
                    player.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                    cancel();
                }

                tick++;
            }
        }.runTaskTimer(this, 0L, 1L);
        }
