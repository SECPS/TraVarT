package at.jku.cps.travart.core.transformation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import at.jku.cps.travart.core.benchmarking.AdditionalConstraintEvent;
import at.jku.cps.travart.core.benchmarking.NewFeatureEvent;
import at.jku.cps.travart.core.benchmarking.OneToNTransformationEvent;
import at.jku.cps.travart.core.common.IStatistics;
import at.jku.cps.travart.core.common.ITransformationObserver;
import de.vill.model.FeatureModel;

/** The old events of the plugins have to reach the observer. */
class AbstractBenchmarkingTransformerTest {

	private static class OldTransformer extends AbstractBenchmarkingTransformer<String> {

		@Override
		public String transformInner(FeatureModel model, String modelName, STRATEGY strategy) {
			if (bus != null) {
				bus.post(new NewFeatureEvent(Instant.now(), "A", 0));
				bus.post(new OneToNTransformationEvent(Instant.now(), "B", 0));
				bus.post(new AdditionalConstraintEvent(Instant.now(), "C", 0, 2));
			}
			return modelName;
		}

		@Override
		public FeatureModel transformInner(String model, String modelName, STRATEGY strategy) {
			return null;
		}

		@Override
		public IStatistics<String> getTargetStatistics() {
			throw new UnsupportedOperationException();
		}
	}

	@Test
	void eventsReachTheObserver() throws Exception {
		List<String> events = new ArrayList<>();
		OldTransformer transformer = new OldTransformer();
		transformer.setObserver(new ITransformationObserver() {
			@Override
			public void elementAdded(String name) {
				events.add("added");
			}

			@Override
			public void elementSplit(String name) {
				events.add("split");
			}

			@Override
			public void constraintAdded(String name) {
				events.add("constraint");
			}
		});
		assertEquals("m", transformer.transform((FeatureModel) null, "m"));
		assertEquals(List.of("added", "split", "constraint", "constraint"), events);

		transformer.setObserver(null);
		transformer.transform((FeatureModel) null, "m");
		assertEquals(4, events.size());
		assertNull(transformer.getBus());
	}
}
