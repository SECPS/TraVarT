package at.jku.cps.travart.core.helpers;

import de.vill.main.UVLModelFactory;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.constraint.Constraint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Writes and reads single features and constraints of a UVL model as text in one
 * line, for example <code>Real Weight {cost 80}</code>. The plugins store these
 * texts as metadata if their language cannot express an element, so that the way
 * back can restore it.
 */
public final class UVLTexts {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String PLACEHOLDER = "F";
    /**
     * The UVL library does not add quotes to these names, and then it cannot read
     * them.
     */
    private static final Set<String> KEYWORDS = Set.of(
            "include",
            "features",
            "imports",
            "namespace",
            "as",
            "constraint",
            "constraints",
            "cardinality",
            "String",
            "Boolean",
            "Integer",
            "Real",
            "len",
            "sum",
            "avg",
            "floor",
            "ceil",
            "Type",
            "Arithmetic",
            "or",
            "alternative",
            "optional",
            "mandatory",
            "true",
            "false");
    /** The constraints at a feature are written like all others. */
    private static final Set<String> CONSTRAINT_ATTRIBUTES = Set.of("constraint", "constraints");

    private UVLTexts() {}

    /**
     * Writes a feature as in UVL, but without the features below it and without
     * its constraints.
     *
     * @param feature
     *            the feature to write
     * @return the text in one line
     */
    public static String writeFeature(final Feature feature) {
        final Feature copy = new Feature(PLACEHOLDER);
        copy.setCardinality(feature.getCardinality());
        feature.getAttributes().forEach((key, value) -> {
            if (!CONSTRAINT_ATTRIBUTES.contains(key)) {
                copy.getAttributes().put(key, value);
            }
        });
        final String name = feature.getFeatureName();
        final boolean needsQuotes = !name.matches("[A-Za-z]\\w*") || KEYWORDS.contains(name);
        return (feature.getFeatureType() == null ? "" : feature.getFeatureType().getName() + " ")
                + (needsQuotes ? "\"" + name + "\"" : name)
                + copy.toStringAsRoot("").strip().substring(PLACEHOLDER.length());
    }

    /**
     * Reads features that were written with {@link #writeFeature(Feature)}. All
     * texts are read at once, because this is much faster.
     *
     * @param texts
     *            the texts of the features
     * @return the feature for each text. Texts that are not valid are left out
     *         with a warning
     */
    public static Map<String, Feature> readFeatures(final Collection<String> texts) {
        final List<String> different = texts.stream().distinct().toList();
        if (different.isEmpty()) {
            return Map.of();
        }
        try {
            return parseFeatures(different);
        } catch (final RuntimeException e) {
            final Map<String, Feature> result = new HashMap<>();
            for (final String text : different) {
                try {
                    result.putAll(parseFeatures(List.of(text)));
                } catch (final RuntimeException single) {
                    LOGGER.warn("The metadata \"{}\" is ignored, it is not a valid feature", text);
                }
            }
            return result;
        }
    }

    private static Map<String, Feature> parseFeatures(final List<String> texts) {
        // The name of the root contains a character that no feature of a normal
        // model has
        final StringBuilder model = new StringBuilder("features\n\t\"# root\"\n\t\toptional\n");
        texts.forEach(text -> model.append("\t\t\t").append(text).append('\n'));
        final List<Feature> features = new UVLModelFactory()
                .parse(model.toString())
                .getRootFeature()
                .getChildren()
                .getFirst()
                .getFeatures();
        if (features.size() != texts.size()
                || features.stream().anyMatch(f -> !f.getChildren().isEmpty())) {
            throw new IllegalStateException("Not every line is a feature");
        }
        final Map<String, Feature> result = new HashMap<>();
        for (int i = 0; i < texts.size(); i++) {
            result.put(texts.get(i), features.get(i));
        }
        return result;
    }

    /**
     * Writes a constraint as in UVL.
     *
     * @param constraint
     *            the constraint to write
     * @return the text in one line
     */
    public static String writeConstraint(final Constraint constraint) {
        return constraint.toString(true, "");
    }

    /**
     * Adds constraints that were written with
     * {@link #writeConstraint(Constraint)}. A constraint can use features and
     * attributes, so it is read together with the model. Constraints that the
     * model already has are not added again. Constraints that do not fit to the
     * model are left out with a warning.
     *
     * @param model
     *            the model with all features and attributes
     * @param texts
     *            the texts of the constraints
     * @return the same model if there is nothing to add, otherwise a new one
     */
    public static FeatureModel addConstraints(final FeatureModel model, final Collection<String> texts) {
        if (texts.isEmpty()) {
            return model;
        }
        final Set<String> existing =
                model.getConstraints().stream().map(UVLTexts::writeConstraint).collect(Collectors.toSet());
        final List<String> missing =
                texts.stream().distinct().filter(t -> !existing.contains(t)).toList();
        if (missing.isEmpty()) {
            return model;
        }
        final Optional<FeatureModel> all = readWithConstraints(model, missing);
        if (all.isPresent()) {
            return all.get();
        }
        final List<String> valid = new ArrayList<>();
        for (final String text : missing) {
            if (readWithConstraints(model, List.of(text)).isPresent()) {
                valid.add(text);
            } else {
                LOGGER.warn("The metadata \"{}\" is ignored, it is not a constraint that fits to the model", text);
            }
        }
        return valid.isEmpty() ? model : readWithConstraints(model, valid).orElse(model);
    }

    private static Optional<FeatureModel> readWithConstraints(
            final FeatureModel model, final List<String> constraints) {
        final StringBuilder text = new StringBuilder(model.toString());
        if (model.getOwnConstraints().isEmpty()) {
            text.append("\nconstraints\n");
        }
        constraints.forEach(c -> text.append('\t').append(c).append('\n'));
        try {
            final FeatureModel result = new UVLModelFactory().parse(text.toString());
            // Without the attribute, the library reads A.cost < 5 as A < 5
            final List<String> added = result.getOwnConstraints().stream()
                    .skip(model.getOwnConstraints().size())
                    .map(c -> withoutFormat(writeConstraint(c)))
                    .toList();
            final boolean isComplete = added.equals(
                            constraints.stream().map(UVLTexts::withoutFormat).toList())
                    && result.getFeatureMap()
                            .keySet()
                            .equals(model.getFeatureMap().keySet());
            return isComplete ? Optional.of(result) : Optional.empty();
        } catch (final RuntimeException e) {
            LOGGER.debug("The model cannot be read with the constraints {}", constraints, e);
            return Optional.empty();
        }
    }

    private static String withoutFormat(final String constraint) {
        return constraint.replaceAll("[\\s\"()]", "");
    }
}
