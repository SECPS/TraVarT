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
package at.jku.cps.travart.core.optimize.cli;

import at.jku.cps.travart.core.cli.ICommandExtension;
import at.jku.cps.travart.core.common.IModelOptimizer.STRATEGY;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import at.jku.cps.travart.core.optimize.DefaultCoreModelOptimizer;
import de.vill.model.FeatureModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * The command <code>optimize</code>: makes UVL models smaller, for example
 * after a transformation. Their valid configurations stay the same.
 */
@Command(
        name = "optimize",
        version = "0.0.1",
        description =
                "Makes UVL models smaller, for example after a transformation. Their valid configurations stay the same.")
public class OptimizeCommand implements ICommandExtension {

    private static final String EXTENSION = UVLSerializer.UVL_FORMAT.extension();

    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", description = "The UVL model to optimize, or a folder with UVL models.")
    private Path source;

    @Parameters(index = "1", description = "The folder for the optimized models. Their names stay the same.")
    private Path target;

    @Option(
            names = "--strategy",
            defaultValue = "FULL",
            description =
                    "What is optimized: ${COMPLETION-CANDIDATES}. CONSTRAINT needs fewer constraints, UNIT_OF_VARIABILITY removes features that can never be selected, and FULL (default) does both.")
    private STRATEGY strategy;

    @Override
    public Integer call() throws IOException {
        if (Files.notExists(source)) {
            throw new ParameterException(spec.commandLine(), "The model or folder " + source + " does not exist");
        }
        if (Files.isRegularFile(target)) {
            throw new ParameterException(spec.commandLine(), "The target " + target + " has to be a folder");
        }
        Files.createDirectories(target);
        final Path folder =
                Files.isDirectory(source) ? source : source.toAbsolutePath().getParent();
        if (Files.isSameFile(folder, target)) {
            throw new ParameterException(
                    spec.commandLine(),
                    "The target has to be another folder, otherwise the models would be overwritten");
        }
        int failed = 0;
        for (final Path file : findModels()) {
            try {
                optimize(file);
            } catch (IOException | NotSupportedVariabilityTypeException | RuntimeException e) {
                failed++;
                spec.commandLine().getErr().println(file.getFileName() + " was not optimized: " + e.getMessage());
            }
        }
        return failed == 0 ? 0 : 1;
    }

    private List<Path> findModels() throws IOException {
        if (!Files.isDirectory(source)) {
            return List.of(source);
        }
        try (Stream<Path> files = Files.list(source)) {
            return files.filter(file -> file.toString().endsWith(EXTENSION))
                    .sorted()
                    .toList();
        }
    }

    private void optimize(final Path file) throws IOException, NotSupportedVariabilityTypeException {
        final FeatureModel model = new UVLDeserializer().deserializeFromFile(file);
        final int features = model.getFeatureMap().size();
        final int constraints = model.getOwnConstraints().size();
        DefaultCoreModelOptimizer.getInstance().optimize(model, strategy);
        new UVLSerializer().serializeToFile(model, target.resolve(file.getFileName()));
        spec.commandLine()
                .getOut()
                .printf(
                        "%s: features %d -> %d, constraints %d -> %d%n",
                        file.getFileName(),
                        features,
                        model.getFeatureMap().size(),
                        constraints,
                        model.getOwnConstraints().size());
    }
}
