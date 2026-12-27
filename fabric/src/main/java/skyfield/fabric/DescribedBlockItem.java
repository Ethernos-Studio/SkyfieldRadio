package skyfield.fabric;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/** Block item with concise in-game usage lines so equipment purpose is discoverable without docs. */
public final class DescribedBlockItem extends BlockItem {
	private final List<String> lines;
	public DescribedBlockItem(Block block, Properties properties, List<String> lines) {
		super(block, properties);
		this.lines = lines;
	}
	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> consumer, TooltipFlag flag) {
		for (String line : lines) consumer.accept(Component.literal("§7" + line));
	}
}
