package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.BookMemories;
import com.mcspacesim.thoughts.Notebook;
import com.mcspacesim.thoughts.mixin.BookEditAccess;
import com.mcspacesim.thoughts.mixin.BookViewAccess;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.LecternScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;

final class VanillaBooks {
    private VanillaBooks() {}

    static void attach(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (screen instanceof BookViewScreen && screen.getClass().getName().equals("wenjian.client.FieldPages$Reader")) {
            Notebook owner = ThoughtClient.book;
            if (owner == null) return;
            int x = screen.width / 2 + 98;
            var open = new Folio.Key(Folio.NOTE, "打开思绪", x, 16, Math.min(68, screen.width - x - 2),
                    19, Folio.Style.ACTION, false, b -> {
                var client = Minecraft.getInstance();
                if (client.screen == screen && ThoughtClient.book == owner)
                    client.setScreen(ThoughtScreen.observations(screen));
            });
            open.setTooltip(Tooltip.create(Component.literal("打开生物观察画布，可连线、写下猜想或添加待办。")));
            event.addListener(open);
            return;
        }
        if (screen.getClass() != BookEditScreen.class && screen.getClass() != BookViewScreen.class
                && screen.getClass() != LecternScreen.class) return;
        Notebook owner = ThoughtClient.book;
        if (owner == null) return;
        // Stay on the vanilla screen. In particular, never save, sign or close a draft here.
        int x = screen.width / 2 + 98;
        var button = new Folio.Key(Folio.MEMORY, "加入思绪", x, 16, Math.min(68, screen.width - x - 2),
                19, Folio.Style.ACTION, false, b -> {
            if (Minecraft.getInstance().screen != screen || ThoughtClient.book != owner) return;
            String message;
            try {
                boolean added = snapshot(screen, owner);
                if (added) { ThoughtClient.changed(); ThoughtClient.flush(); }
                message = !ThoughtClient.error.isEmpty() ? ThoughtClient.error
                        : added ? "已加入思绪 · 回忆" : "此版本已在回忆中";
                b.setMessage(Component.literal(added ? "已加入" : "已收录"));
            } catch (IllegalArgumentException problem) {
                message = problem.getMessage();
                b.setMessage(Component.literal("未加入"));
            }
            b.setTooltip(Tooltip.create(Component.literal(message + "\n再次点击可收录修改后的版本")));
        });
        button.setTooltip(Tooltip.create(Component.literal("将全书文字存为本机回忆，包含未保存的草稿。原书不变。")));
        event.addListener(button);
    }

    private static boolean snapshot(Screen screen, Notebook owner) {
        if (screen instanceof BookEditAccess edit)
            return BookMemories.remember(owner, true, "", "", edit.thoughts$draftPages());

        // Use the reader's filtered components. Never follow click/hover events or decode custom data.
        var visible = ((BookViewAccess)screen).thoughts$visibleBook().pages();
        var mc = Minecraft.getInstance();
        boolean filter = mc.isTextFilteringEnabled();
        List<ItemStack> sources = screen instanceof LecternScreen lectern ? List.of(lectern.getMenu().getBook())
                : mc.player == null ? List.of() : List.of(mc.player.getMainHandItem(), mc.player.getOffhandItem());
        String title = "", author = "";
        source: for (var stack : sources) {
            var written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
            if (written == null || written.pages().size() != visible.size()) continue;
            // Vanilla's BookAccess keeps the filtered component instances. Comparing only the
            // text could attach the main-hand author to an identical story in the off hand.
            var candidate = written.getPages(filter);
            for (int i = 0; i < visible.size(); i++) if (candidate.get(i) != visible.get(i)) continue source;
            var custom = stack.get(DataComponents.CUSTOM_DATA);
            Notebook.require(custom == null || !custom.contains("WenjianGRU"), "请在《文件》中阅读并记录标题");
            title = written.title().get(filter);
            author = written.author();
            break;
        }
        return BookMemories.remember(owner, false, title, author, visible.stream().map(Component::getString).toList());
    }
}
