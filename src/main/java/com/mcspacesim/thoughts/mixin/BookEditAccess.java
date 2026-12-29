package com.mcspacesim.thoughts.mixin;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BookEditScreen.class)
public interface BookEditAccess {
    @Accessor("pages") List<String> thoughts$draftPages();
}
