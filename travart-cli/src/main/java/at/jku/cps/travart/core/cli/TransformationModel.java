package at.jku.cps.travart.core.cli;

import at.jku.cps.travart.core.FeatureModelStatistics;
import at.jku.cps.travart.core.common.IDeserializer;
import at.jku.cps.travart.core.common.IModelTransformer;
import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.common.IPlugin;
import at.jku.cps.travart.core.common.ISerializer;
import at.jku.cps.travart.core.common.IStatistics;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.vill.model.FeatureModel;
import java.io.IOException;
import java.nio.file.Path;
import org.apache.logging.log4j.Logger;

/**
 * A model during a transformation, together with its language. The model is
 * always transformed and written by its own language, so the compiler can check
 * that the types fit.
 */
public sealed interface TransformationModel {

    /**
     * Transforms a UVL model to the given language, or a model of the given
     * language to UVL.
     */
    TransformationModel transform(Language<?> language, String modelName, STRATEGY strategy, boolean intermediate)
            throws NotSupportedVariabilityTypeException;

    /**
     * Returns the number of elements, for example the number of features, or null
     * if the plugin has no statistics.
     */
    Integer size();

    /**
     * Logs how many elements this model has, separated by kind. Does nothing if the
     * plugin has no statistics.
     */
    void logStatistics(Logger logger);

    /** Returns the extension of a file in the language of this model. */
    String fileExtension();

    /** Writes this model in its language. */
    Path write(Path file) throws IOException, NotSupportedVariabilityTypeException;

    /**
     * The language of a plugin. The same transformer is used for all files.
     *
     * @param <T> the type of the models
     */
    record Language<T>(
            IStatistics<T> statistics,
            IDeserializer<T> deserializer,
            ISerializer<T> serializer,
            IModelTransformer<T> transformer) {

        static <T> Language<T> of(IPlugin<T> plugin) {
            return new Language<>(
                    statisticsOf(plugin), plugin.getDeserializer(), plugin.getSerializer(), plugin.getTransformer());
        }

        private static <T> IStatistics<T> statisticsOf(IPlugin<T> plugin) {
            try {
                return plugin.getStatistics();
            } catch (UnsupportedOperationException e) {
                return null;
            }
        }

        TransformationModel read(Path file) throws IOException, NotSupportedVariabilityTypeException {
            return new PluginModel<>(this, deserializer.deserializeFromFile(file));
        }

        private TransformationModel fromUvl(
                FeatureModel model, String modelName, STRATEGY strategy, boolean intermediate)
                throws NotSupportedVariabilityTypeException {
            return new PluginModel<>(this, transformer.transform(model, modelName, strategy, intermediate));
        }

        /** Returns a short name for the log messages. */
        @Override
        public String toString() {
            return transformer.getClass().getSimpleName();
        }
    }

    /** A UVL model. */
    record UvlModel(FeatureModel model) implements TransformationModel {

        @Override
        public TransformationModel transform(
                Language<?> language, String modelName, STRATEGY strategy, boolean intermediate)
                throws NotSupportedVariabilityTypeException {
            return language.fromUvl(model, modelName, strategy, intermediate);
        }

        @Override
        public Integer size() {
            return new FeatureModelStatistics().getVariabilityElementsCount(model);
        }

        @Override
        public void logStatistics(Logger logger) {
            new FeatureModelStatistics().logModelStatistics(logger, model);
        }

        @Override
        public String fileExtension() {
            return new UVLSerializer().getFileExtension();
        }

        @Override
        public Path write(Path file) throws IOException, NotSupportedVariabilityTypeException {
            return new UVLSerializer().serializeToFile(model, file);
        }
    }

    /** A model in the language of a plugin. */
    record PluginModel<T>(Language<T> language, T model) implements TransformationModel {

        @Override
        public TransformationModel transform(
                Language<?> target, String modelName, STRATEGY strategy, boolean intermediate)
                throws NotSupportedVariabilityTypeException {
            if (target != language) {
                throw new IllegalArgumentException("A model has to be transformed to UVL by its own language");
            }
            return new UvlModel(language.transformer().transform(model, modelName, strategy, intermediate));
        }

        @Override
        public Integer size() {
            return language.statistics() == null ? null : language.statistics().getVariabilityElementsCount(model);
        }

        @Override
        public void logStatistics(Logger logger) {
            if (language.statistics() != null) {
                language.statistics().logModelStatistics(logger, model);
            }
        }

        @Override
        public String fileExtension() {
            return language.serializer().getFileExtension();
        }

        @Override
        public Path write(Path file) throws IOException, NotSupportedVariabilityTypeException {
            return language.serializer().serializeToFile(model, file);
        }
    }
}
