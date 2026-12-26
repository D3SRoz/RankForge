package dev.rankforge;

import org.bukkit.Bukkit;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

/** Runs the web editor against a simulated server: gradlew previewEditor */
public final class EditorPreview {
    public static void main(String[] args) throws Exception {
        ServerMock server = MockBukkit.mock();
        RankForgePlugin plugin = MockBukkit.load(RankForgePlugin.class);
        server.addPlayer("Steve");
        server.addPlayer("Alex");
        plugin.web().stop();
        plugin.getConfig().set("web.port", 8767);
        plugin.web().start();
        plugin.web().sendLink(Bukkit.getConsoleSender());
        System.out.println(server.getConsoleSender().nextMessage());
        while (true) {
            server.getScheduler().performOneTick();
            Thread.sleep(50);
        }
    }
}
