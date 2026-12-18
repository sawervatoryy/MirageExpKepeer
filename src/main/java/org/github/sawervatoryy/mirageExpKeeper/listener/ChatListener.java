package org.github.sawervatoryy.mirageExpKeeper.listener;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.github.sawervatoryy.mirageExpKeeper.input.ChatInputService;

/** Перехватывает ввод до того, как он попадёт в общий чат. */
public final class ChatListener implements Listener {

    private final ChatInputService chat;

    public ChatListener(ChatInputService chat) {
        this.chat = chat;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        String text = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        if (chat.handle(event.getPlayer(), text)) {
            event.setCancelled(true);
            event.viewers().clear();
        }
    }
}
