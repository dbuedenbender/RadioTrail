package io.github.dbuedenbender.radiotrail.ui;

import java.lang.reflect.Constructor;
import javafx.util.Callback;

/**
 * Creates the FXML controllers and passes them the {@link AppContext}: controllers with a constructor
 * {@code (AppContext)} receive it, all others are created without arguments.
 */
public final class ControllerFactory implements Callback<Class<?>, Object> {

    private final AppContext context;

    public ControllerFactory(AppContext context) {
        this.context = context;
    }

    @Override
    public Object call(Class<?> type) {
        try {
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
