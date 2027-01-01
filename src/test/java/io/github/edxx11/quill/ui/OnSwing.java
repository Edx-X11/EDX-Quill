package io.github.edxx11.quill.ui;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Runs tests on Swing's own thread, as the app does: from another one, now and then they'd get in each other's way. */
final class OnSwing implements InvocationInterceptor {

    @Override
    public void interceptTestMethod(Invocation<Void> test, ReflectiveInvocationContext<Method> about, ExtensionContext context) throws Throwable {
        Throwable[] wrong = {null};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    test.proceed();
                } catch (Throwable t) {
                    wrong[0] = t;
                }
            });
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        if (wrong[0] != null) throw wrong[0];
    }
}
