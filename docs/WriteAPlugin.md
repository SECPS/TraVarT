# Write a Plugin

A plugin adds one language to TraVarT. It depends on `travart-core` only.

1. **Model:** write a class for the models of the language, if there is no library for it.
2. **Read and write:** implement `IDeserializer` and `ISerializer`.
3. **Transform:** implement `IModelTransformer`, which transforms the models to UVL and from UVL. There are two strategies:
    - `ONE_WAY`: the result can be used on its own. It is not intended to be transformed back.
    - `ROUNDTRIP`: the result contains additional information, so that it can be transformed back.

   With both, the valid configurations have to stay the same.
4. **Count:** implement `IStatistics`, which counts the elements and constraints of a model.
5. **Entry point:** implement `IPlugin`, which returns the objects of the other classes. Annotate it with `@Extension`, so that the command line finds it.
6. **Optional:** implement `IObservableTransformer` in the transformer, to tell what happens during a transformation. See [What a Plugin Has to Do](Measurement.md#what-a-plugin-has-to-do).
7. **Jar:** build a jar that contains the libraries of the plugin, but not `travart-core`. The manifest needs the entries `Plugin-Id`, `Plugin-Version` and `Plugin-Class`.

The [Kconfig plugin](https://github.com/transforming-variability-artifacts/TraVarT-Kconfig-Language) is a complete example, including the `pom.xml` that builds the jar.

A transformer should not have static fields that change, so that several transformations can run at the same time, for example in a web application. Constraints that only repeat something do not have to be avoided in the plugin, because this is the task of the [optimizer](Optimizer.md).

## The Packages of `travart-core`

All packages start with `at.jku.cps.travart.core`:

|Package|Content|
|-------|-------|
|`common`|The interfaces: `IPlugin` and `ILanguage` for a language, `IDeserializer` to read, `ISerializer` to write, `IModelTransformer` to transform, `IObservableTransformer` to tell what happens during a transformation|
|`basic`, `io`, `printer`|UVL as a language: reading, writing and printing|
|`helpers`, `transformation`|Finds the plugins (`TraVarTPluginManager`), and helps with features and constraints (`TraVarTUtils`)|
|`optimize`|Removes constraints that are not needed, see [Optimizing Models](Optimizer.md)|
|`verify`|Checks UVL models|
