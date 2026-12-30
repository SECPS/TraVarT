package at.jku.cps.travart.core.benchmarking;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;

/**
 * Finds the benchmarks that are registered in <code>META-INF/services</code>.
 */
public class Benchmarks {

	/** Creates all benchmarks, sorted by their names. */
	public List<IBenchmark> all() {
		// The class loader of the thread does not know them in every application
		return ServiceLoader.load(IBenchmark.class, IBenchmark.class.getClassLoader()).stream()
				.map(ServiceLoader.Provider::get).sorted(Comparator.comparing(IBenchmark::getId)).toList();
	}

	/** Returns the names of all benchmarks. */
	public List<String> names() {
		return all().stream().map(IBenchmark::getId).toList();
	}

	/**
	 * Creates some of the benchmarks, sorted by their names.
	 *
	 * @throws IllegalArgumentException if there is no benchmark with one of the
	 *                                  names
	 */
	public List<IBenchmark> withNames(Collection<String> names) {
		if (!names().containsAll(names)) {
			throw new IllegalArgumentException(
					"Unknown benchmark in " + names + ". There are: " + String.join(", ", names()));
		}
		return all().stream().filter(b -> names.contains(b.getId())).toList();
	}
}
