/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla
 * Public License, v. 2.0. If a copy of the MPL was not distributed
 * with this file, You can obtain one at
 * https://mozilla.org/MPL/2.0/.
 *
 * Contributors:
 *     @author Kevin Feichtinger
 *
 * Copyright 2023 Johannes Kepler University Linz
 * LIT Cyber-Physical Systems Lab
 * All rights reserved
 *******************************************************************************/
package at.jku.cps.travart.core.cli;

import at.jku.cps.travart.core.common.IDeserializer;
import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.common.IPlugin;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.exception.TransformationException;
import at.jku.cps.travart.core.helpers.TraVarTPluginManager;
import at.jku.cps.travart.core.io.TraVarTFileUtils;
import at.jku.cps.travart.core.io.UVLDeserializer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * `transform` command for transforming variability artifacts. Child command of
 * {@link TraVarTCommand}.
 *
 * Other modules can extend this command. For every file, the methods are called
 * in this order: {@link #isSkipped}, {@link #read}, {@link #transform} for each
 * step, and {@link #finish}.
 */
@Command(
        name = "transform",
        version = "0.0.1",
        description = "Transforms the given variability artifacts into another type.")
public class TransformCommand implements Callable<Integer> {

    private static final Logger LOGGER = LogManager.getLogger(TransformCommand.class);

    private static final String CORE_MODEL_UVL = "UVL";

    private static String toStringList(final Iterable<String> fileExtensions) {
        StringBuilder builder = new StringBuilder();
        builder.append("{ ");
        for (String extension : fileExtensions) {
            builder.append(extension).append(",");
        }
        builder.deleteCharAt(builder.lastIndexOf(","));
        builder.append(" }");
        return builder.toString();
    }

    @Parameters(
            index = "0",
            description =
                    "The source path to the variability artifact to transform. If the path is a folder, each variability artifact of the given type (-soureType) is transformed.")
    private Path sourcePath;

    @Parameters(
            index = "1",
            description =
                    "The output path to which the variability artifact is transformed. If the source is given as a folder, this parameter must be a folder too.")
    private Path targetPath;

    @Option(
            names = {"-st", "-sourceType", "--st", "--sourceType", "--source-type"},
            required = true,
            description = "The mandatory type of the source variability artifacts, as listed in the plugin command.")
    private String sourceType;

    @Option(
            names = {"-tt", "-targetType", "--tt", "--targetType", "--target-type"},
            required = true,
            description =
                    "The mandatory target type of the transformed variability artifacts, as listed by the plugin command.")
    private String targetType;

    @Option(
            names = {"--blacklist-file"},
            required = false,
            description =
                    "File with CR-seperated list of file names. Files that match with any of the names from the given file will be ignored/skipped.")
    private Path blacklistFile;

    private List<String> blacklistedNames;

    @Option(
            names = {"--strategy"},
            required = false,
            defaultValue = "ONE_WAY",
            description =
                    "Transformation strategy to use: ROUNDTRIP or ONE_WAY. Will default to ONE_WAY if none given.")
    private STRATEGY strategy;

    @Option(
            names = {"--inplace-roundtrip"},
            description =
                    "Set only if --strategy was set to ROUNDTRIP. Does an in-place roundtrip transformation over the targetType.")
    private boolean inPlaceRoundtrip;

    @Option(
            names = {"--no-serialize"},
            description =
                    "Do not serialize after transformation. Especially useful if the plugin used does not have a robust serializer.")
    private boolean skipSerialization;

    @Option(
            names = {"--strict"},
            description =
                    "Whether TraVarT should abort if the underlying plugin throws an exception. This is only relevant when multiple models are being transformed.")
    private boolean strict;

    @Option(
            names = {"--timeout"},
            defaultValue = "5",
            description = "Timeout in seconds for (de-)serializing models. Defaults to 5 seconds.")
    private long timeout;

    /** Reads a file in the source language. */
    @FunctionalInterface
    private interface SourceReader {
        TransformationModel read(Path file) throws IOException, NotSupportedVariabilityTypeException;
    }

    private IDeserializer<?> deserializer;
    private SourceReader sourceReader;
    // Every language transforms one step, from UVL or to UVL
    private final Deque<TransformationModel.Language<?>> steps = new ArrayDeque<>();

    @Override
    public Integer call() throws Exception {
        LOGGER.debug("Verify parameters...");
        if (sourceType.equalsIgnoreCase(targetType)) {
            LOGGER.error("Source and Target type are equal, no transformation needed");
            return 1;
        }
        LOGGER.debug("Verify the given paths...");
        if (!(Files.isRegularFile(sourcePath) || Files.isDirectory(sourcePath))) {
            LOGGER.error("Given source path is not a valid one!");
            return 2;
        }
        if (!(Files.isRegularFile(targetPath) || Files.isDirectory(targetPath))) {
            if (Files.exists(targetPath)) {
                LOGGER.error("Given target path is not a valid one!");
                return 3;
            }
            targetPath.toFile().mkdirs();
        }
        if (Objects.nonNull(blacklistFile)) {
            LOGGER.debug("Reading blacklist file: {}", blacklistFile.toAbsolutePath());
            if (Files.exists(blacklistFile) && Files.isRegularFile(blacklistFile)) {
                blacklistedNames = Files.readAllLines(blacklistFile);
                LOGGER.debug("Blacklisted {} files!", blacklistedNames.size());
            } else {
                LOGGER.error("Path to blacklist file given, but the given file is not valid.");
                return 4;
            }
        }
        // Collect necessary information for transformations
        LOGGER.debug("Initialize transformations...");
        int init = initializeTransformations();
        if (init != 0) {
            LOGGER.error("Unable to initialize plugins! Check installed plugins using command \"plugin\".");
            return 5;
        }
        // Run transformations
        LOGGER.debug("Starting transformation of variability artifacts...");
        try {
            start();
            if (Files.isRegularFile(sourcePath)) {
                return isSkipped(sourcePath) ? -1 : transformSingleFile(sourcePath);
            }
            return transformDirectory();
        } catch (IOException | NotSupportedVariabilityTypeException ex) {
            LOGGER.error("Error while handling files...");
            LOGGER.error(ex.toString());
            throw new TransformationException(ex);
        }
    }

    /** Is called once, before the first file. */
    protected void start() throws IOException {}

    /** Tells whether the models are transformed back to the source language. */
    protected boolean hasWayBack() {
        return inPlaceRoundtrip;
    }

    protected String getTargetType() {
        return targetType;
    }

    /** Tells whether a file is left out. */
    protected boolean isSkipped(Path file) {
        LOGGER.debug("Is this file blacklisted?");
        if (Objects.nonNull(blacklistedNames)
                && blacklistedNames.contains(file.getFileName().toString())) {
            System.out.println("Blacklisted file, skipping...");
            return true;
        }
        return false;
    }

    /** Reads a file. */
    protected TransformationModel read(Path file) throws IOException, NotSupportedVariabilityTypeException {
        return sourceReader.read(file);
    }

    /**
     * Transforms a model to UVL, or from UVL to the language.
     *
     * @param intermediate whether another step follows
     */
    protected TransformationModel transform(
            TransformationModel model, TransformationModel.Language<?> language, String modelName, boolean intermediate)
            throws NotSupportedVariabilityTypeException {
        return model.transform(language, modelName, strategy, intermediate);
    }

    /** Is called after each file, also if it could not be transformed. */
    protected void finish(Path file, TransformationResult result) throws IOException {}

    private int initializeTransformations() {
        if (CORE_MODEL_UVL.equalsIgnoreCase(sourceType)) {
            LOGGER.debug("Detected source type UVL...");
            UVLDeserializer uvlDeserializer = new UVLDeserializer();
            deserializer = uvlDeserializer;
            sourceReader = file -> new TransformationModel.UvlModel(uvlDeserializer.deserializeFromFile(file));
        } else {
            var sourceTypePlugin = findPlugin(sourceType);
            if (sourceTypePlugin == null) {
                LOGGER.error("Could not find plugin for given source type!");
                return 1;
            }
            LOGGER.debug("Detected source type {}...", sourceTypePlugin.getName());
            TransformationModel.Language<?> language = TransformationModel.Language.of(sourceTypePlugin);
            deserializer = language.deserializer();
            sourceReader = language::read;
            steps.add(language);
        }

        if (CORE_MODEL_UVL.equalsIgnoreCase(targetType)) {
            LOGGER.debug("Detected target type UVL...");
        } else {
            var targetTypePlugin = findPlugin(targetType);
            if (targetTypePlugin == null) {
                LOGGER.error("Could not find plugin for given target type!");
                return 2;
            }
            LOGGER.debug("Detected target type {}...", targetTypePlugin.getName());
            steps.add(TransformationModel.Language.of(targetTypePlugin));
        }

        if (hasWayBack()) {
            // Add return trip to queue
            steps.addAll(steps.reversed());
        }

        if (skipSerialization) {
            LOGGER.info("Won't write target model!");
        }

        LOGGER.info("Scheduled transformation order: {}", steps);

        return 0;
    }

    private static IPlugin<?> findPlugin(final String type) {
        LOGGER.debug("Try to find plugin for type {}...", type);
        Optional<IPlugin<?>> plugin = TraVarTPluginManager.getAvailablePlugins().values().stream()
                .filter(v -> v.getName().equalsIgnoreCase(type))
                .findFirst();
        if (plugin.isPresent()) {
            return plugin.get();
        }
        LOGGER.debug("No matching plugin for given type = {} found.", type);
        return null;
    }

    private Integer transformDirectory() throws IOException, NotSupportedVariabilityTypeException {
        Set<Path> files = new TreeSet<>(Comparator.comparingLong((Path p) -> {
                    try {
                        return Files.size(p);
                    } catch (IOException e) {
                        return Long.MAX_VALUE;
                    }
                })
                .thenComparing(Comparator.comparing(Path::toString)));
        int counter = 0;
        LOGGER.debug(String.format("Collect files of type %s...", toStringList(deserializer.fileExtensions())));
        for (String extension : deserializer.fileExtensions()) {
            Set<Path> filesFound = TraVarTFileUtils.getPathSet(sourcePath, extension);
            files.addAll(filesFound);
            LOGGER.debug(String.format("%d files with extension %s found...", filesFound.size(), extension));
        }
        LOGGER.debug(String.format("%d files to transform...", files.size()));
        for (Path file : files) {
            if (isSkipped(file)) {
                counter--;
                continue;
            }
            int result = transformSingleFile(file);
            if (result != 0 && strict) {
                LOGGER.error(String.format("Error during transformation of file %s...", file.getFileName()));
                return result;
            } else if (result == -999) { // FIXME Smelly code
                LOGGER.error("Timeout with misbehaving thread, aborting!");
                return result;
            } else {
                // Use counter as the modifier on files.size()
                // Counter will be -1 if it isn't 0
                counter += result;
            }
        }
        if (!strict) {
            LOGGER.info("Unstrict mode: " + (counter + files.size()) + " from "
                    + files.size()
                    + " files could be successfully transformed.");
        }
        return 0;
    }

    private Integer transformSingleFile(final Path file) throws IOException, NotSupportedVariabilityTypeException {
        LOGGER.debug("Start transforming file {}...", file.getFileName());

        LOGGER.debug("Attempting to deserialize {} with {}", file.getFileName(), deserializer);
        TransformationModel model;
        try {
            model = runWithTimeout("deserializer", () -> read(file));
        } catch (Exception e) {
            return fail(
                    file,
                    "Deserializer",
                    e,
                    TransformationResult.FAILED_DESERIALIZATION,
                    TransformationResult.TIMEOUT_DESERIALIZATION);
        }

        LOGGER.info("Currently scheduled: {} transformation step(s)", steps.size());
        var transformationIterator = steps.iterator();
        while (transformationIterator.hasNext()) {
            var language = transformationIterator.next();
            boolean intermediate = transformationIterator.hasNext();
            LOGGER.info(
                    "Will invoke transformer {} with STRATEGY = {}, intermediate step: {}",
                    language,
                    strategy,
                    intermediate);
            final var source = model;
            try {
                // UVL is the pivot model: every step is either from UVL or to UVL
                model = runWithTimeout("transformation", () -> {
                    TransformationModel result =
                            transform(source, language, file.getFileName().toString(), intermediate);
                    if (LOGGER.isInfoEnabled()) {
                        result.logStatistics(LOGGER);
                    }
                    return result;
                });
            } catch (Exception e) {
                return fail(
                        file,
                        "Transformer",
                        e,
                        TransformationResult.FAILED_TRANSFORMATION,
                        TransformationResult.TIMEOUT_TRANSFORMATION);
            }
        }

        if (!skipSerialization) {
            final var result = model;
            Path newPath = targetPath.resolve(file.getFileName() + result.fileExtension());
            LOGGER.debug("Write transformed file to {}...", newPath.toAbsolutePath());
            try {
                runWithTimeout("serializer", () -> result.write(newPath));
            } catch (Exception e) {
                return fail(
                        file,
                        "Serializer",
                        e,
                        TransformationResult.FAILED_SERIALIZATION,
                        TransformationResult.TIMEOUT_SERIALIZATION);
            }
        }

        finish(file, TransformationResult.SUCCESS);
        return 0;
    }

    /** Runs a task in its own thread, and stops waiting after the timeout. */
    private <T> T runWithTimeout(String name, Callable<T> task) throws Exception {
        FutureTask<T> future = new FutureTask<>(task);
        Thread thread = new Thread(future, "timeout-runner_" + name);
        thread.setDaemon(true);
        thread.start();
        try {
            return future.get(timeout, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            LOGGER.debug("Timeout detected, canceling submitted job...");
            future.cancel(true);
            if (thread.isAlive()) {
                LOGGER.error("Worker thread is misbehaving, still running despite timeout + interruption!");
            }
            throw e;
        }
    }

    /**
     * Reports that a file could not be transformed.
     *
     * @return the result for this file. After a timeout, no other file is
     *         transformed, because the thread can still be running.
     */
    private int fail(Path file, String step, Exception e, TransformationResult failed, TransformationResult timedOut)
            throws IOException {
        if (strict) {
            throw new Error(e);
        }
        System.err.println(
                step + " failed! " + file.getFileName() + ", unstrict mode -> continue with next model in batch");
        System.err.println(
                step + " reports: " + e.getClass().descriptorString() + " with " + e.getMessage() + ", caused by");
        e.printStackTrace();
        if (!(e instanceof TimeoutException)) {
            finish(file, failed);
            return -1;
        }
        LOGGER.error("Consider using a blacklist.");
        if (Objects.nonNull(blacklistFile) && Files.exists(blacklistFile)) {
            LOGGER.warn("Blacklist file was given, adding offending file to blacklist...");
            Files.write(
                    blacklistFile,
                    List.of(file.getFileName().toString()),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }
        finish(file, timedOut);
        return -999;
    }
}
