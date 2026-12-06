package app.kiloquest.wear;

import org.junit.Test;

/** Gives the pure Java state checks a standard Android Gradle/JUnit entry point. */
public class PassengerPauseRequestJUnitTest {
    @Test public void acceptsOnlyCurrentAuthenticatedReceipt() {
        PassengerPauseRequestTest.main(new String[0]);
    }
}
