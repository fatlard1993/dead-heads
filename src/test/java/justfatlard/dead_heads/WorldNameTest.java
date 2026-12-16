package justfatlard.dead_heads;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldNameTest {
	@Test
	void theGamesWorldsReadByName() {
		assertEquals("in the Nether", "in " + DeadHeadManager.unnamedWorld(Identifier.withDefaultNamespace("the_nether")));
		assertEquals("in the End", "in " + DeadHeadManager.unnamedWorld(Identifier.withDefaultNamespace("the_end")));
		assertEquals("in the Overworld", "in " + DeadHeadManager.unnamedWorld(Identifier.withDefaultNamespace("overworld")));
	}

	@Test
	void anotherModsWorldGainsTheOnce() {
		assertEquals("in the pocket", "in " + DeadHeadManager.unnamedWorld(Identifier.fromNamespaceAndPath("some-mod", "pocket")));
		assertEquals("in the deep dark", "in " + DeadHeadManager.unnamedWorld(Identifier.fromNamespaceAndPath("some-mod", "the_deep_dark")));
	}
}
