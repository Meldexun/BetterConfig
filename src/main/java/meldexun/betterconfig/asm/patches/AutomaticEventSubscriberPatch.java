package meldexun.betterconfig.asm.patches;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import meldexun.asmutil2.ASMUtil;
import meldexun.asmutil2.IClassTransformerRegistry;
import meldexun.betterconfig.ConfigManager;
import meldexun.betterconfig.api.BetterConfig;
import net.minecraftforge.fml.common.LoaderException;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.discovery.ASMDataTable;
import net.minecraftforge.fml.common.discovery.ASMDataTable.ASMData;

public class AutomaticEventSubscriberPatch {

	// Meant to be as close as possible to ConfigManager#sync in FMLModContainer#constructMod
	// But FMLModContainer can't be modified due to Cleanroom loading it extremely early.

	public static void register(IClassTransformerRegistry registry) {
		registry.add("net.minecraftforge.fml.common.AutomaticEventSubscriber", "inject", 0, method -> {
			method.instructions.insert(ASMUtil.listOf(
					new VarInsnNode(Opcodes.ALOAD, 0),
					new VarInsnNode(Opcodes.ALOAD, 1),
					new MethodInsnNode(Opcodes.INVOKESTATIC, "meldexun/betterconfig/asm/patches/AutomaticEventSubscriberPatch$Hook", "registerConfigs", "(Lnet/minecraftforge/fml/common/ModContainer;Lnet/minecraftforge/fml/common/discovery/ASMDataTable;)V", false)));
		});
	}

	public static class Hook {

		public static void registerConfigs(ModContainer modContainer, ASMDataTable asmData) {
			for (ASMData target : asmData.getAnnotationsFor(modContainer).get(BetterConfig.class.getName())) {
				try {
					ConfigManager.register(Class.forName(target.getClassName().replace('/', '.')));
				} catch (ClassNotFoundException e) {
					throw new LoaderException(e);
				}
			}
			ConfigManager.sync(modContainer.getModId());
		}

	}

}
