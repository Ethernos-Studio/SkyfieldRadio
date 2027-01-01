package skyfield.fabric;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** RTL2832U-R820T USB SDR module item, installed into a network server's internal USB slot. */
public final class SdrModuleItem extends Item {
	public SdrModuleItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> consumer, TooltipFlag flag) {
		consumer.accept(Component.literal("§7RTL2832U 解调器 + R820T 硅调谐器"));
		consumer.accept(Component.literal("§7调谐范围：24–1766 MHz（含 0.5–24 MHz HF 直采）"));
		consumer.accept(Component.literal("§7用法：放入网络服务器的模块槽，再给服务器接电源线与同轴天线"));
	}
}
