package justfatlard.rain_walker.integration;

import java.util.List;
import justfatlard.village_quests.api.DialogueRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * A librarian who has the book and will part with it for a price.
 *
 * <p>Rain Walker comes from an enchanting table, a lake or a chest, and every one
 * of those is a roll: a player can do everything right for a hundred hours
 * without seeing one. None of them is a plan.
 *
 * <p>A librarian selling a book is the oldest idiom in the game for exactly this
 * problem, and it is a shop rather than a quest because there is nothing to do:
 * you have emeralds, they have the book, and at sixty reputation they have
 * decided you are the sort of person who should have it.
 */
public final class BookOfferDialogue {
	private BookOfferDialogue() {}

	private static final String OPTION_ID = "rain-walker:book";

	/** A sure thing where every other route is a roll, so it costs more than a boat and asks for more than a boat did. */
	private static final int MIN_REPUTATION = 60;
	private static final int PRICE = 32;

	private static final ResourceKey<Enchantment> RAIN_WALKER = ResourceKey.create(
		Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath("rain-walker", "rain_walker"));

	public static void register() {
		DialogueRegistry.registerProfessionDialogue("librarian", (villager, player, reputation) -> {
			// Only while it is actually coming down. The provider is asked every time
			// a conversation opens, so the sky is free to change its mind.
			if (!villager.level().isRaining()) return List.of();

			return List.of(new DialogueRegistry.DialogueOption(
				OPTION_ID,
				Component.literal("Do you have a book for this rain?"),
				MIN_REPUTATION, Integer.MAX_VALUE));
		});

		// The question opens the offer; the purchase is its own button. The old
		// handler charged the moment the question was clicked.
		DialogueRegistry.registerRichDialogueHandler(OPTION_ID, (villager, player, optionId) ->
			DialogueRegistry.Reply.of("I do! It's called Rain Walker, and it goes on your boots. It costs " + PRICE
					+ " emeralds, and I only sell it while it's raining. Would you like it?")
				.option("Pay " + PRICE + " emeralds", BookOfferDialogue::sell)
				.walkAway("Not today, thank you."));
	}

	private static DialogueRegistry.Reply sell(net.minecraft.world.entity.npc.villager.Villager villager,
			ServerPlayer player, String optionId) {
		if (countEmeralds(player) < PRICE) {
			return DialogueRegistry.Reply.of("You don't have enough. It costs " + PRICE + " emeralds. Come back while it's still raining.")
				.walkAway("I'll come back.");
		}

		ItemStack book = enchantedBook(player);
		if (book == null) {
			return DialogueRegistry.Reply.of("I'm sorry, I can't find the book. Please try again later.")
				.walkAway("I'll come back.");
		}

		takeEmeralds(player);
		if (!player.getInventory().add(book)) {
			player.drop(book, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}

		return DialogueRegistry.Reply.of(
			"Here you are! Put it on your boots with an anvil, then go out in the rain and jump. Ice appears under your feet "
				+ "as you come down, so a fall won't hurt you. It only works while it's raining.")
			.walkAway("Thank you!");
	}

	/** Null when the enchantment is not in this world's registry, rather than a crash. */
	private static ItemStack enchantedBook(ServerPlayer player) {
		return player.level().registryAccess()
			.lookup(Registries.ENCHANTMENT)
			.flatMap(registry -> registry.get(RAIN_WALKER))
			.map(BookOfferDialogue::bookOf)
			.orElse(null);
	}

	private static ItemStack bookOf(Holder.Reference<Enchantment> enchantment) {
		ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		stored.set(enchantment, 1);
		book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
		return book;
	}

	private static int countEmeralds(ServerPlayer player) {
		int found = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.is(Items.EMERALD)) found += stack.getCount();
		}
		return found;
	}

	private static void takeEmeralds(ServerPlayer player) {
		int remaining = PRICE;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (remaining <= 0) return;
			if (!stack.is(Items.EMERALD)) continue;

			int taken = Math.min(remaining, stack.getCount());
			stack.shrink(taken);
			remaining -= taken;
		}
	}
}
