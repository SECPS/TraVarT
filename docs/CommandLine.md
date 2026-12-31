# Command Line

The command line loads the plugins from a folder, so you can use it without writing code. The easiest way to try it is [TraVarT-Example](https://github.com/transforming-variability-artifacts/TraVarT-Example): its script `setup.sh` builds everything and puts it into the right folders.

## Start it from this repository

1. Build TraVarT with `mvn install`.
2. Copy the plugins into the folder `plugins` in the main folder. Create it if it does not exist. Every plugin needs its complete jar, whose name ends with `-plugin.jar` or `-all.jar`.
3. Run a command in the main folder, for example the list of the plugins:

   ```
   mvn -q exec:java -Dexec.args="plugin"
   ```

In the following, `travart` stands for this call or for `travart.sh` of the example.

## Commands

|Command|What it does|
|-------|------------|
|`plugin`|Lists the plugins that were found, with the name of their language|
|`transform`|Transforms a model, or all models in a folder|
|`measure`|Does the same, and measures the transformations, see [Measurement.md](Measurement.md). Only available with the module `travart-measurement-cli`|
|`optimize`|Makes UVL models smaller, see [Optimizer.md](Optimizer.md). Only available with the module `travart-optimizer-cli`|
|`help`|Explains a command, e.g., `help transform`|

If something cannot be transformed, there is a warning, e.g., `WARN  FeatureIDE cannot store the attributes [cost], they are lost`. Warnings and errors are written to the error output. The option `-v` or `--verbose` shows everything that happens. It works with every command.

## Transform

```
travart transform car.uvl results --source-type UVL --target-type Kconfig
```

The first argument is a model or a folder with models, the second one is the folder for the results. The result of `car.uvl` is `results/car.uvl.Kconfig`. In a folder, only the files directly in it are transformed.

|Option|Meaning|
|------|-------|
|`--source-type`, `-st`|Language of the models: `UVL`, or a name from the command `plugin`. Required|
|`--target-type`, `-tt`|Language of the results. Required|
|`--strategy`|`ONE_WAY` (default) or `ROUNDTRIP`. The result of `ONE_WAY` is not intended to be transformed back, `ROUNDTRIP` stores additional information for this|
|`--inplace-roundtrip`|Transforms the model back directly, so the result is in the source language. Use it with `--strategy ROUNDTRIP`|
|`--timeout`|Seconds for each step (reading, transforming, writing) before it is stopped. 5 by default, large models need more|
|`--blacklist-file`|Text file with one file name per line. These models are skipped. A model that takes too long is added to it|
|`--strict`|Stops at the first model that cannot be transformed. Otherwise, the next model follows|
|`--no-serialize`|Does not write the results|

If a step takes too long, no further models are transformed, because the step can still be running in the background.
