package dev.rankforge.player;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.rank.Grant;
import dev.rankforge.rank.PermissionResolver;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.rank.RankView;
import dev.rankforge.util.Durations;
import dev.rankforge.util.Text;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Gives ranks to players, and gives online players the permissions and prefix of their rank. */
public final class PlayerService {
    private final Plugin plugin;
    private final RankStore store;
    private final PermissionBundles bundles;
    private final PrefixDisplay prefixes;
    private volatile RankView view;

    public PlayerService(Plugin plugin, RankStore store) {
        this.plugin = plugin;
        this.store = store;
        this.bundles = new PermissionBundles(plugin);
        this.prefixes = new PrefixDisplay(plugin);
    }

    /** The latest rank data. Safe from any thread. */
    public RankView view() {
        return view;
    }

    // Changing ranks

    /** Gives a player a rank, saves it, and tells them. A blank reason is filled in for you. */
    public void grant(UUID id, String name, String rank, Duration length, String reason, String by) {
        store.grant(id, name, rank, length, reasonOrUsual(reason, id, store.rank(rank)), by);
        store.commit();
        announce(id);
    }

    /** The reason as typed, or the usual one if it is blank. */
    public String reasonOrUsual(String reason, UUID id, Rank rank) {
        return reason.isBlank() ? usualReason(id, rank) : reason.trim();
    }

    /** Promotion or Demotion, going by weight. */
    public String usualReason(UUID id, Rank rank) {
        int change = Integer.compare(rank.weight(), store.rankOf(id).weight());
        return change > 0 ? "Promotion" : change < 0 ? "Demotion" : "Rank change";
    }

    /** Logs a player's new rank and tells them about it if they are online. */
    public void announce(UUID id) {
        PlayerEntry entry = store.player(id);
        Rank rank = store.rankOf(id);
        Grant grant = entry.grant();
        String details = ".";
        String giver = "";
        if (grant != null) {
            // Rounded up, so a rank given for 30 days doesn't say 29 days 23 hours.
            String length = grant.temporary() ? " for " + Durations.format(grant.left().plusMillis(999)) : "";
            details = length + ". Reason: " + grant.reason();
            giver = " (by " + grant.by() + ")";
        }
        plugin.getLogger().info(entry.name() + " is now " + rank.id() + details + giver);
        tell(id, Text.info("You are now ").append(Text.parse(rank.displayName())).append(Text.info(details)));
    }

    /** Ends timed ranks that have run out. Runs every second. */
    public void expire() {
        store.expire(System.currentTimeMillis()).forEach((id, lost) -> {
            Rank now = store.rankOf(id);
            plugin.getLogger().info(store.player(id).name() + "'s " + lost + " rank ended; they are now " + now.id());
            tell(id, Text.info("Your ").append(Text.parse(store.rank(lost).displayName()))
                    .append(Text.info(" rank has ended. You are now "))
                    .append(Text.parse(now.displayName())).append(Text.info(".")));
        });
    }

    private static void tell(UUID id, Component message) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            online.sendMessage(message);
        }
    }

    // Applying ranks

    /** Whether a player may manage ranks, even if they are offline. */
    public boolean isAdmin(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            return online.hasPermission(RankForgePlugin.ADMIN);
        }
        Boolean fromRank = permissions(store.rankOf(id), RegisteredPermissions.withChildren()).get(RankForgePlugin.ADMIN);
        return fromRank != null ? fromRank : Bukkit.getOfflinePlayer(id).isOp();
    }

    /** Brings everyone online up to date with the store. */
    public void refreshAll() {
        Map<String, Map<String, Boolean>> registered = RegisteredPermissions.withChildren();
        view = RankView.of(store, registered);
        prefixes.removeNameTags();
        Bukkit.getOnlinePlayers().forEach(p -> refresh(p, registered));
    }

    /** Takes back everything given to online players. */
    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            bundles.detach(player);
            prefixes.resetTabName(player);
        }
        prefixes.removeNameTags();
    }

    void refresh(Player player) {
        refresh(player, RegisteredPermissions.withChildren());
    }

    void forget(Player player) {
        bundles.detach(player);
        prefixes.forget(player);
    }

    /** Safe from any thread. */
    Component prefixOf(Player player) {
        return prefixes.prefixOf(player);
    }

    private void refresh(Player player, Map<String, Map<String, Boolean>> registered) {
        Rank rank = store.rankOf(player.getUniqueId());
        bundles.attach(player, permissions(rank, registered));
        prefixes.show(player, rank);
    }

    private Map<String, Boolean> permissions(Rank rank, Map<String, Map<String, Boolean>> registered) {
        return PermissionResolver.expand(PermissionResolver.inherited(rank, store::rank), registered);
    }
}
