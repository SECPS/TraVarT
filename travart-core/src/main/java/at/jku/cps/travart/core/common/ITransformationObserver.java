package at.jku.cps.travart.core.common;

/**
 * Is told what a transformer does during a transformation, for example to
 * measure it. Every method does nothing by default.
 *
 * @see IObservableTransformer
 */
public interface ITransformationObserver {

    /**
     * An element was added to the target model.
     *
     * @param name the name of the new element
     */
    default void elementAdded(String name) {}

    /**
     * One element of the source model needs several elements in the target model.
     *
     * @param name the name of the element in the source model
     */
    default void elementSplit(String name) {}

    /**
     * A constraint was added that the source model does not have.
     *
     * @param name the name of the element that needs the constraint
     */
    default void constraintAdded(String name) {}
}
