package at.jku.cps.travart.core.benchmarking;

import java.util.Collections;
import java.util.List;

/**
 * Counts how often a transformer needs several elements for one element, or an
 * additional constraint. The result stays empty if the transformer reports
 * nothing at all, not even a new element.
 */
public class TransformationComplexityBenchmark implements IBenchmark {

	private int hits;
	private boolean reported;

	@Override
	public String getId() {
		return "complexity";
	}

	@Override
	public void elementAdded(String name) {
		reported = true;
	}

	@Override
	public void elementSplit(String name) {
		reported = true;
		hits++;
	}

	@Override
	public void constraintAdded(String name) {
		reported = true;
		hits++;
	}

	@Override
	public List<Integer> getResults() {
		return Collections.singletonList(reported ? hits : null);
	}
}
