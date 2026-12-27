package dev.rankforge.gui;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.util.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Asks a player to type something in chat, without anyone else seeing it. */
public final class ChatPrompt implements Listener {
    private record Question(Consumer<String> answer, Runnable cancelled) {}

    private static final long TIMEOUT_TICKS = 20 * 60;

    private final RankForgePlugin plugin;
    private final Map<UUID, Question> waiting = new ConcurrentHashMap<>();

    public ChatPrompt(RankForgePlugin plugin) {
        this.plugin = plugin;
    }

    public void ask(Player player, String question, Consumer<String> answer, Runnable cancelled) {
        player.closeInventory();
        player.sendMessage(Text.good(question));
        player.sendMessage(Text.info("Type your answer in chat, or type cancel."));
        Question entry = new Question(answer, cancelled);
        waiting.put(player.getUniqueId(), entry);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (waiting.remove(player.getUniqueId(), entry)) {
                player.sendMessage(Text.info("Timed out waiting for your answer."));
            }
        }, TIMEOUT_TICKS);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Question question = waiting.remove(player.getUniqueId());
        if (question == null) {
            return;
        }
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.originalMessage()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !player.hasPermission(RankForgePlugin.ADMIN)) {
                return;
            }
            if (text.equalsIgnoreCase("cancel")) {
                question.cancelled().run();
            } else {
                question.answer().accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        waiting.remove(event.getPlayer().getUniqueId());
    }
}
