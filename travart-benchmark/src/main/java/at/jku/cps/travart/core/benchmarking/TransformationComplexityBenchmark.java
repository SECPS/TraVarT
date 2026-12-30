package at.jku.cps.travart.core.benchmarking;

import java.util.List;

/**
 * Counts how often a transformer needs several elements for one element, or an
 * additional constraint. Transformers that report nothing have the result 0.
 */
public class TransformationComplexityBenchmark implements IBenchmark {

	private int hits;

	@Override
	public String getId() {
		return "complexity";
	}

	@Override
	public void elementSplit(String name) {
		hits++;
	}

	@Override
	public void constraintAdded(String name) {
		hits++;
	}

	@Override
	public List<Integer> getResults() {
		return List.of(hits);
	}
}
