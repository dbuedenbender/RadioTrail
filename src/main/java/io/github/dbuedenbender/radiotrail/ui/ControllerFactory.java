package io.github.dbuedenbender.radiotrail.ui;

import java.lang.reflect.Constructor;
import javafx.util.Callback;

/**
 * Creates the FXML controllers and injects the {@link AppContext} and, for controllers that navigate, the
 * {@link Navigator}: constructors {@code (AppContext, Navigator)} and {@code (AppContext)} are supported,
 * all others are created without arguments.
 */
public final class ControllerFactory implements Callback<Class<?>, Object> {

    private final AppContext context;
    private final Navigator navigator;

    public ControllerFactory(AppContext context, Navigator navigator) {
        this.context = context;
        this.navigator = navigator;
    }

    @Override
    public Object call(Class<?> type) {
        try {
            for (Constructor<?> c : type.getConstructors()) {
                if (c.getParameterCount() == 2 && c.getParameterTypes()[0] == AppContext.class
                        && c.getParameterTypes()[1] == Navigator.class) {
                    return c.newInstance(context, navigator);
                }
            }
            for (Constructor<?> c : type.getConstructors()) {
                if (c.getParameterCount() == 1 && c.getParameterTypes()[0] == AppContext.class) {
                    return c.newInstance(context);
                }
            }
            return type.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Controller " + type.getName() + " cannot be created", e);
        }
    }
}
