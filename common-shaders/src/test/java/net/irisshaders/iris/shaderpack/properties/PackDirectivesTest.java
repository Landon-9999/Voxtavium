package net.irisshaders.iris.shaderpack.properties;

import net.irisshaders.iris.shaderpack.parsing.ConstDirectiveParser;
import net.irisshaders.iris.shaderpack.parsing.DispatchingDirectiveHolder;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PackDirectivesTest {
	@Test
	void wetnessAndDrynessHalfLivesRemainIndependent() {
		PackDirectives directives = new PackDirectives(Set.of(), ShaderProperties.empty());
		DispatchingDirectiveHolder holder = new DispatchingDirectiveHolder();
		directives.acceptDirectivesFrom(holder);

		ConstDirectiveParser.findDirectives("""
			const float wetnessHalflife = 40.0;
			const float drynessHalflife = 5.0;
			""").forEach(holder::processDirective);

		assertEquals(40.0f, directives.getWetnessHalfLife());
		assertEquals(5.0f, directives.getDrynessHalfLife());
	}
}
