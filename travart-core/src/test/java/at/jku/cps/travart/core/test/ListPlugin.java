package at.jku.cps.travart.core.test;

import at.jku.cps.travart.core.common.Format;
import at.jku.cps.travart.core.common.IDeserializer;
import at.jku.cps.travart.core.common.IModelTransformer;
import at.jku.cps.travart.core.common.IObservableTransformer;
import at.jku.cps.travart.core.common.IPlugin;
import at.jku.cps.travart.core.common.ISerializer;
import at.jku.cps.travart.core.common.IStatistics;
import at.jku.cps.travart.core.common.ITransformationObserver;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.Group.GroupType;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Logger;
import org.pf4j.Extension;

/**
 * A small plugin for the tests. A model of its language is a list of names, one
 * per line, and every name is an optional feature. It is used in all modules, and registered in
 * <code>META-INF/extensions.idx</code> of the test resources.
 */
@Extension
public class ListPlugin implements IPlugin<ListPlugin.Names> {

    static final String NAME = "List";

    /** How long it takes to count the names, in milliseconds. */
    public static long countingTime;

    /** Whether the plugin has statistics. */
    public static boolean hasStatistics = true;

    static final String EXTENSION = ".list";

    /** The model of the language. */
    record Names(List<String> names) {}

    @Override
    public IModelTransformer<Names> getTransformer() {
        return new Transformer();
    }

    @Override
    public IDeserializer<Names> getDeserializer() {
        return new Deserializer();
    }

    @Override
    public ISerializer<Names> getSerializer() {
        return new Serializer();
    }

    @Override
    public IStatistics<Names> getStatistics() {
        if (!hasStatistics) {
            throw new UnsupportedOperationException("Not implemented");
        }
        return new Statistics();
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public String getAbbreviation() {
        return NAME;
    }

    @Override
    public String getVersion() {
        return "test";
    }

    @Override
    public String getId() {
        return "list-plugin";
    }

    @Override
    public Iterable<String> getSupportedFileExtensions() {
        return List.of(EXTENSION);
    }

    static class Statistics implements IStatistics<Names> {

        @Override
        public int getVariabilityElementsCount(Names model) {
            try {
                Thread.sleep(countingTime);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return model.names().size();
        }

        @Override
        public int getConstraintsCount(Names model) {
            return 0;
        }

        @Override
        public void logModelStatistics(Logger logger, Names model) {
            logger.info("#Names: {}", model.names().size());
        }
    }

    /** Reports every name as a new element, and the root as split. */
    static class Transformer implements IModelTransformer<Names>, IObservableTransformer {

        private ITransformationObserver observer;

        @Override
        public void setObserver(ITransformationObserver observer) {
            this.observer = observer;
        }

        @Override
        public FeatureModel transform(Names model, String modelName, STRATEGY level, boolean intermediate)
                throws NotSupportedVariabilityTypeException {
            String features =
                    model.names().stream().map(n -> "            " + n + "\n").collect(Collectors.joining());
            return new UVLDeserializer()
                    .deserialize("features\n    Root\n        optional\n" + features, UVLSerializer.UVL_FORMAT);
        }

        @Override
        public Names transform(FeatureModel model, String modelName, STRATEGY level, boolean intermediate) {
            List<String> names = TraVarTUtils.getChildren(model.getRootFeature(), GroupType.OPTIONAL).stream()
                    .map(Feature::getFeatureName)
                    .sorted()
                    .toList();
            if (observer != null) {
                names.forEach(observer::elementAdded);
                observer.elementSplit(model.getRootFeature().getFeatureName());
                observer.constraintAdded(model.getRootFeature().getFeatureName());
            }
            return new Names(names);
        }
    }

    static class Deserializer implements IDeserializer<Names> {

        @Override
        public Names deserialize(String serial, Format format) throws NotSupportedVariabilityTypeException {
            if (serial.contains("?")) {
                throw new NotSupportedVariabilityTypeException("Not a list of names");
            }
            return new Names(serial.lines().toList());
        }

        @Override
        public Iterable<Format> supportedFormats() {
            return List.of(new Format("List", EXTENSION, true, true));
        }
    }

    static class Serializer implements ISerializer<Names> {

        @Override
        public String serialize(Names model) {
            return String.join("\n", model.names()) + "\n";
        }

        @Override
        public Format getFormat() {
            return new Format("List", EXTENSION, true, true);
        }
    }
}
