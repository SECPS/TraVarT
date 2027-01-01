package at.jku.cps.travart.core.measurement;

import at.jku.cps.travart.core.common.ITransformationObserver;
import java.util.List;

/**
 * Measures the transformation of one model. For every model, a new object is
 * created. A new metric needs an entry in <code>META-INF/services</code>.
 */
public interface IMetric extends ITransformationObserver {

    /** Returns the name for the option <code>--metrics</code>. */
    String getId();

    /** Returns the names of the columns in the results file. */
    default List<String> getResultsHeader() {
        return List.of(getId());
    }

    /** Returns one result for each column. Null means that there is none. */
    List<? extends Number> getResults();

    /**
     * Is called after each measured transformation. There is more than one if a
     * model is transformed in several steps.
     *
     * @param sourceSize  the number of elements before the transformation, or
     *                    null if the plugin cannot count them
     * @param targetSize  the number of elements after the transformation, or null
     *                    if the plugin cannot count them
     * @param nanoseconds how long the transformation took, without reading,
     *                    counting and writing
     */
    default void transformed(Integer sourceSize, Integer targetSize, long nanoseconds) {}
}
