# TraVarT

TraVarT transforms variability models from one language to another. The Universal Variability Language ([UVL](https://universal-variability-language.github.io/)) is always in the middle: a model is first transformed to UVL, and then to the target language. UVL is part of TraVarT, every other language is added by a plugin.

```mermaid
flowchart LR
    S["Model in language A"] -->|"plugin A"| U(("UVL"))
    U -->|"plugin B"| T["Model in language B"]
```

New to TraVarT? [TraVarT-Example](https://github.com/transforming-variability-artifacts/TraVarT-Example) shows the command line and small Java programs with all plugins.

## Modules

This repository contains four modules. The plugins are in their own repositories.

```mermaid
flowchart TB
    CLI["<b>travart-cli</b><br/>command line"] --> CORE
    MEASURE["<b>travart-measurement</b><br/>measures"] --> CORE
    MCLI["<b>travart-measurement-cli</b><br/>command measure"] --> CLI
    MCLI --> MEASURE
    APP["Your Java<br/>program"] --> CORE
    K["Plugin<br/>Kconfig"] --> CORE
    F["Plugin<br/>FeatureIDE"] --> CORE
    D["Plugin<br/>DOPLER"] --> CORE
    CORE["<b>travart-core</b><br/>UVL, interfaces for the plugins, optimizer, statistics"]
    classDef here fill:#cfe8fc,stroke:#1f6feb,color:#0b2545
    classDef other fill:#f0f0f0,stroke:#8c8c8c,color:#222222
    class MCLI,MEASURE,CLI,CORE here
    class APP,K,F,D other
```

Blue: in this repository. An arrow means "depends on". `travart-core` knows neither the command line nor the plugins. The command line finds the plugins when it starts, a Java program adds the ones that it needs as Maven dependencies.

|Module|Content|Use it|
|------|-------|------|
|`travart-core`|Reads and writes UVL, contains the interfaces for the plugins, and finds the plugins|in a Java program, or to write a plugin|
|`travart-cli`|The command line. It brings `travart-core` with it|to transform files without writing code|
|`travart-measurement`|Measures transformations. It does not need the command line|to measure in a Java program|
|`travart-measurement-cli`|The command line with the additional command `measure`. It brings the three other modules with it|to measure many models on the command line|

|Plugin|Repository|
|------|----------|
|Kconfig|[TraVarT-Kconfig-Language](https://github.com/transforming-variability-artifacts/TraVarT-Kconfig-Language)|
|FeatureIDE|[TraVarT-FeatureIDEPlugin](https://github.com/transforming-variability-artifacts/TraVarT-FeatureIDEPlugin)|
|DOPLER|[TraVarT-DOPLERPlugin](https://github.com/transforming-variability-artifacts/TraVarT-DOPLERPlugin)|

## Documentation

|I want to|Read|
|---------|----|
|try TraVarT with all plugins|[TraVarT-Example](https://github.com/transforming-variability-artifacts/TraVarT-Example)|
|transform files without writing code|[Command Line](docs/CommandLine.md)|
|use TraVarT in a Java program|[Use TraVarT in Java](#use-travart-in-java)|
|add a language|[Write a Plugin](docs/WriteAPlugin.md)|
|measure transformations|[Measuring Transformations](docs/Measurement.md)|
|remove constraints that are not needed|[Optimizing Models](docs/Optimizer.md)|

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

## Publications
Start with the first one. If you use TraVarT in your work, please cite it.

1. **The approach:** K. Feichtinger, J. Stöbich, D. Romano, R. Rabiser: [TRAVART: An Approach for Transforming Variability Models](https://doi.org/10.1145/3442391.3442400), VaMoS 2021
2. **What can get lost in a roundtrip:** K. Feichtinger, C. Sundermann, T. Thüm, R. Rabiser: [It's Your Loss: Classifying Information Loss During Variability Model Roundtrip Transformations](https://doi.org/10.1145/3546932.3546990), SPLC 2022
3. **The language in the middle:** D. Benavides, C. Sundermann, K. Feichtinger, J. A. Galindo, R. Rabiser, T. Thüm: [UVL: Feature Modelling with the Universal Variability Language](https://doi.org/10.1016/j.jss.2024.112326), Journal of Systems and Software, 2025
4. **When transformations are useful, and what they need:** K. Feichtinger, R. Rabiser: [Towards Transforming Variability Models: Usage Scenarios, Required Capabilities and Challenges](https://doi.org/10.1145/3382026.3425768), SPLC 2020
5. **The first idea:** K. Feichtinger, R. Rabiser: [Variability Model Transformations: Towards Unifying Variability Modeling](https://doi.org/10.1109/SEAA51224.2020.00037), SEAA 2020
