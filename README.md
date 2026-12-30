# TraVarT

TraVarT transforms variability models from one language to another. The Universal Variability Language ([UVL](https://universal-variability-language.github.io/)) is always in the middle: a model is first transformed to UVL, and then to the target language. UVL is part of TraVarT, every other language is added by a plugin.

```mermaid
flowchart LR
    S["Model in language A"] -->|"plugin A"| U(("UVL"))
    U -->|"plugin B"| T["Model in language B"]
```

New to TraVarT? [TraVarT-Example](https://github.com/transforming-variability-artifacts/TraVarT-Example) shows the command line and small Java programs with all plugins.

## Modules

This repository contains three modules. The plugins are in their own repositories.

```mermaid
flowchart TB
    BENCH["<b>travart-benchmark</b><br/>measures transformations"] --> CLI
    CLI["<b>travart-cli</b><br/>command line"] --> CORE
    APP["Your Java<br/>program"] --> CORE
    K["Plugin<br/>Kconfig"] --> CORE
    F["Plugin<br/>FeatureIDE"] --> CORE
    D["Plugin<br/>DOPLER"] --> CORE
    CORE["<b>travart-core</b><br/>UVL, interfaces for the plugins, optimizer, statistics"]
    classDef here fill:#cfe8fc,stroke:#1f6feb,color:#0b2545
    classDef other fill:#f0f0f0,stroke:#8c8c8c,color:#222222
    class BENCH,CLI,CORE here
    class APP,K,F,D other
```

Blue: in this repository. An arrow means "depends on". `travart-core` knows neither the command line nor the plugins. The command line finds the plugins when it starts, a Java program adds the ones that it needs as Maven dependencies.

|Module|Content|Use it|
|------|-------|------|
|`travart-core`|Reads and writes UVL, contains the interfaces for the plugins, and finds the plugins|in a Java program, or to write a plugin|
|`travart-cli`|The command line. It brings `travart-core` with it|to transform files without writing code|
|`travart-benchmark`|Adds the command `benchmark` to the command line. It brings `travart-cli` with it|to measure how long transformations take|

|Plugin|Repository|
|------|----------|
|Kconfig|[TraVarT-Kconfig-Language](https://github.com/transforming-variability-artifacts/TraVarT-Kconfig-Language)|
|FeatureIDE|[TraVarT-FeatureIDEPlugin](https://github.com/transforming-variability-artifacts/TraVarT-FeatureIDEPlugin)|
|DOPLER|[TraVarT-DOPLERPlugin](https://github.com/transforming-variability-artifacts/TraVarT-DOPLERPlugin)|

### Inside `travart-core`

All packages start with `at.jku.cps.travart.core`:

|Package|Content|
|-------|-------|
|`common`|The interfaces: `IPlugin` and `ILanguage` for a language, `IDeserializer` to read, `ISerializer` to write, `IModelTransformer` to transform|
|`basic`, `io`, `printer`|UVL as a language: reading, writing and printing|
|`helpers`|Finds the plugins (`TraVarTPluginManager`), and helps with features and constraints (`TraVarTUtils`)|
|`optimize`|Removes constraints that are not needed, see [Optimizing Models](#optimizing-models)|
|`verify`|Checks UVL models|
|`benchmarking`, `transformation`|Old classes to measure transformations. They are removed when all plugins use `IObservableTransformer`|

## Build

You need Maven and JDK 21 or newer. In the main folder,

```
mvn install
```

builds all modules, runs the tests, and installs the modules in the local Maven repository. The plugins need this, because TraVarT is not on Maven Central. All modules always have the same version.

## Use TraVarT in Java

Add `travart-core` and the plugins that you need:

```xml
<dependency>
    <groupId>at.jku.cps</groupId>
    <artifactId>travart-core</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
<dependency>
    <groupId>org.pf4j</groupId>
    <artifactId>pf4j</artifactId>
    <version>3.16.1</version>
</dependency>
<dependency>
    <groupId>de.kit.kastel</groupId>
    <artifactId>TraVarT-kconfig</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

`pf4j` is needed because the plugins implement an interface of this library. This transforms a UVL file to Kconfig:

```java
KconfigPluginImpl kconfig = new KconfigPluginImpl();
FeatureModel uvl = new UVL().getDeserializer().deserializeFromFile(Path.of("car.uvl"));
KconfigModel model = kconfig.getTransformer().transform(uvl, "car", STRATEGY.ONE_WAY, false);
kconfig.getSerializer().serializeToFile(model, Path.of("car.Kconfig"));
```

There are two strategies. The result of `ONE_WAY` is used on its own, it is not intended to be transformed back. `ROUNDTRIP` stores additional information in the result, so that it can be transformed back.

## Write a Plugin

A plugin depends on `travart-core` only, and adds one language:

1. Write a class for the models of the language, if there is no library for it.
2. Implement `IDeserializer` and `ISerializer`, which read and write the models.
3. Implement `IModelTransformer`, which transforms the models to UVL and back, for both strategies.
4. Implement `IPlugin`, which returns the three classes, and annotate it with `@Extension`, so that the command line finds it.
5. Optional: implement `IObservableTransformer`, and tell the observer about new elements, split elements and additional constraints. The command `benchmark` counts them.
6. Build a jar that contains the libraries of the plugin, but not `travart-core`. The manifest needs the entries `Plugin-Id`, `Plugin-Version` and `Plugin-Class`.

The [Kconfig plugin](https://github.com/transforming-variability-artifacts/TraVarT-Kconfig-Language) is a complete example, including the `pom.xml` that builds the jar.

## Command Line

To get started, copy over TraVarT plugins (as JAR archives) into the `plugins` folder in this repository (if this folder does not
exist, create it, the path should be ignored by Git).

The command-line interface provides the subcommands `plugin` and `transform`, and `benchmark` if the module `travart-benchmark` is there. An exhaustive list of possible
options and flags for individual subcommands can be viewed by invoking the respective subcommand as a sub-subcommand of `help` i.e., `help plugin`.
If you want to start TraVarT directly off this repository (and not over a compiled JAR file independent from the repository), invoke
the Maven execution plugin over `mvn install` and then `mvn exec:java`, both in the main folder. You can provide command-line arguments while using `exec:java` with `-Dexec.args`. All subcommands are available there.

For clarity, we will shortly introduce the subcommands here:

- `plugin`: This subcommand lists currently detected plugins. There are no flags or sub-subcommands of this subcommand.
- `transform`: This subcommand allows invocation of installed plugins to transform models. It has four mandatory parameters and several optional flags:
    - First command-line parameter should be the path to the source model (model to be transformed).
    - Second command-line parameter should be the path to the target model (this will be created by the end of the transformation).
    - Two mandatory flags are `-st` and `-tt` (or respectively `--source-type` and `--target-type`). These should correspond to the source and target model types, else transformation is not possible.
    - The flag `--blacklist-file` can be used to include some blacklist file while transforming. Blacklisted models (matching by name) won't be transformed.
    - The flag `--strategy` can be used to enforce a certain transformation strategy. By default, TraVarT attempts an one-way transformation. The two possible values here are `ONE_WAY` or `ROUNDTRIP`.
    - The flag `--inplace-roundtrip` can be used alongside `--strategy=ROUNDTRIP`. In-place roundtrip transformation means that the forward transformation is immediately followed by a reverse transformation; i.e. the resulting model is in source type.
    - The flag `--no-serialize` can be used to skip serialization after transformation. When serialization is skipped, the target model is not persisted.
    - The flag `--strict` can be used when working in batch mode (source path is a folder with multiple models). If in strict mode, transformation is aborted after the first timeout/transformation failure.
    - As just mentioned, TraVarT has a default transformation timeout; this is 5 seconds by default. It can be optionally changed to some arbitrary number of seconds over the `--timeout` option.

- `benchmark`: This subcommand transforms models like `transform`, with the same parameters and flags, and measures the transformations. See [Measuring Transformations](#measuring-transformations).

All subcommands also support the `--verbose` flag.

## Measuring Transformations

```
travart benchmark models/ results/ -st UVL -tt Kconfig --write-benchmarks times.csv
```

transforms all models in the folder, and writes one line for each model into `times.csv`. In addition to the flags of `transform`, there are:

|Flag|Meaning|
|----|-------|
|`--benchmark`|What is measured, separated by commas. Everything if not given|
|`--write-benchmarks`|The CSV file for the results. If it exists, the results are added at the end, and models that are already in it are skipped|
|`--reverse-transformation`|Transforms the models back directly, and measures only the way back|

|Benchmark|Columns in the file|
|---------|-------------------|
|`complexity`|`complexity`: how often a plugin needs several elements for one element, or an additional constraint. Only the Kconfig plugin reports this|
|`modelSize`|`initialSize` and `finalSize`: the number of elements before and after the transformation. `expectedDiff`: the new elements that the plugin reports, only for Kconfig|
|`transformationTime`|`transformationTime`: in microseconds, without reading, counting and writing. If a model is transformed in two steps, e.g., from Kconfig to DOPLER, it is the time of both|

The file also contains the name of the model, the target language, the result, and the time to read the model (`deserializationTime`, in microseconds). The first transformations are slower, because Java has just started. The flag `--verbose` also makes them slower.

To add your own benchmark, implement `IBenchmark` and register it in `META-INF/services/at.jku.cps.travart.core.benchmarking.IBenchmark`.

## Optimizing Models

A transformation can add constraints that only repeat what the feature tree already says. So that the transformations stay fast, such constraints are removed in a separate step, the `DefaultCoreModelOptimizer`:

```java
DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.CONSTRAINT);
```

A SAT solver proves every change, so the valid configurations always stay the same. The strategy `CONSTRAINT`

1. makes features mandatory that are selected in every configuration with their parent,
2. creates groups if this makes a constraint unnecessary: `alternative`, `or`, or `[0..1]` for features that only exclude each other,
3. removes constraints that say nothing new.

The strategy `UNIT_OF_VARIABILITY` removes features that can never be selected, with their attributes, and replaces them by "false" in the constraints. `FULL` does both and is the default.

- Comparisons and calculations, e.g., `sum(cost) < 6`, are not interpreted. Such a constraint is only removed if the same comparison appears again.
- Constraints that are written at a feature are used, but not removed.
- A feature that can never be selected stays if it, or a feature below it, has a constraint, is used in a constraint of another feature, or is used in a comparison or calculation.
- Models without a valid configuration, with imports, or with features that have a cardinality are not changed.
- The larger the model, the longer it takes: about 2 seconds for 1,400 features and 1,000 constraints, about 30 seconds for a Linux model with 6,500 features and 3,500 constraints, and about 50 seconds for an automotive model with 18,600 features.

## Publications
Start with the first one. If you use TraVarT in your work, please cite it.

1. **The approach:** K. Feichtinger, J. Stöbich, D. Romano, R. Rabiser: [TRAVART: An Approach for Transforming Variability Models](https://doi.org/10.1145/3442391.3442400), VaMoS 2021
2. **What can get lost in a roundtrip:** K. Feichtinger, C. Sundermann, T. Thüm, R. Rabiser: [It's Your Loss: Classifying Information Loss During Variability Model Roundtrip Transformations](https://doi.org/10.1145/3546932.3546990), SPLC 2022
3. **The language in the middle:** D. Benavides, C. Sundermann, K. Feichtinger, J. A. Galindo, R. Rabiser, T. Thüm: [UVL: Feature Modelling with the Universal Variability Language](https://doi.org/10.1016/j.jss.2024.112326), Journal of Systems and Software, 2025
4. **When transformations are useful, and what they need:** K. Feichtinger, R. Rabiser: [Towards Transforming Variability Models: Usage Scenarios, Required Capabilities and Challenges](https://doi.org/10.1145/3382026.3425768), SPLC 2020
5. **The first idea:** K. Feichtinger, R. Rabiser: [Variability Model Transformations: Towards Unifying Variability Modeling](https://doi.org/10.1109/SEAA51224.2020.00037), SEAA 2020
