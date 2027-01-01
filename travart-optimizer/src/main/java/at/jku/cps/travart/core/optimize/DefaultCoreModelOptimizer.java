/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla
 * Public License, v. 2.0. If a copy of the MPL was not distributed
 * with this file, You can obtain one at
 * https://mozilla.org/MPL/2.0/.
 *
 * Contributors:
 *    @author Kevin Feichtinger
 *
 * Copyright 2026 Karlsruhe Institute of Technology (KIT)
 * KASTEL - Dependability of Software-intensive Systems
 *******************************************************************************/
package at.jku.cps.travart.core.optimize;

import at.jku.cps.travart.core.common.IModelOptimizer;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.logicng.datastructures.Tristate;

/**
 * Optimizes UVL models with a SAT solver. The optimized model always has the
 * same valid configurations as before.
 * <p>
 * Models without a valid configuration, with imports or with feature
 * cardinalities are not changed.
 */
public final class DefaultCoreModelOptimizer implements IModelOptimizer<FeatureModel> {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final DefaultCoreModelOptimizer INSTANCE = new DefaultCoreModelOptimizer();

    private DefaultCoreModelOptimizer() {}

    public static DefaultCoreModelOptimizer getInstance() {
        return INSTANCE;
    }

    @Override
    public void optimize(final FeatureModel model, final STRATEGY strategy) {
        if (model.getRootFeature() == null) {
            LOGGER.warn("The model is not optimized, because it has no features");
            return;
        }
        if (!model.getImports().isEmpty()) {
            LOGGER.warn("The model is not optimized, because it imports other models");
            return;
        }
        if (hasFeatureCardinality(model.getRootFeature())) {
            LOGGER.warn("The model is not optimized, because it has features with a cardinality");
            return;
        }
        // Without the features that are never selected, fewer constraints are needed
        if (strategy != STRATEGY.CONSTRAINT) {
            final ConfigurationSolver solver = new ConfigurationSolver(model);
            if (!hasConfiguration(solver)) {
                return;
            }
            new FeatureOptimizer(model, solver).optimize();
        }
        if (strategy != STRATEGY.UNIT_OF_VARIABILITY) {
            final ConfigurationSolver solver = new ConfigurationSolver(model);
            if (!hasConfiguration(solver)) {
                return;
            }
            new ConstraintOptimizer(model, solver).optimize();
        }
    }

    private static boolean hasConfiguration(final ConfigurationSolver solver) {
        if (solver.findConfiguration(List.of(), List.of()) == Tristate.TRUE) {
            return true;
        }
        LOGGER.warn("The model is not optimized, because no valid configuration was found");
        return false;
    }

    private static boolean hasFeatureCardinality(final Feature feature) {
        return feature.getCardinality() != null
                || feature.getChildren().stream()
                        .flatMap(group -> group.getFeatures().stream())
                        .anyMatch(DefaultCoreModelOptimizer::hasFeatureCardinality);
    }
}
