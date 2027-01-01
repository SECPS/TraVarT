package at.jku.cps.travart.core.measurement;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;

/**
 * Finds the metrics that are registered in <code>META-INF/services</code>.
 */
public class Metrics {

    /** Creates all metrics, sorted by their names. */
    public List<IMetric> all() {
        // The class loader of the thread does not know them in every application
        return ServiceLoader.load(IMetric.class, IMetric.class.getClassLoader()).stream()
                .map(ServiceLoader.Provider::get)
                .sorted(Comparator.comparing(IMetric::getId))
                .toList();
    }

    /** Returns the names of all metrics. */
    public List<String> names() {
        return all().stream().map(IMetric::getId).toList();
    }

    /**
     * Creates some of the metrics, sorted by their names.
     *
     * @throws IllegalArgumentException if there is no metric with one of the
     *                                  names
     */
    public List<IMetric> withNames(Collection<String> names) {
        if (!names().containsAll(names)) {
            throw new IllegalArgumentException(
                    "Unknown metric in " + names + ". There are: " + String.join(", ", names()));
        }
        return all().stream().filter(m -> names.contains(m.getId())).toList();
    }
}
