package io.github.dbuedenbender.radiotrail.cellular;

/**
 * Network registration of the modem. Optional values are null.
 *
 * @param registrationState NetworkRegistrationState: 0 none, 1 deregistered, 2 searching, 3 home, 4 roaming, 5 partner, 6 denied
 * @param providerId        MCC and MNC of the registered network
 * @param dataClass         DataClasses bit of the radio technology currently in use
 * @param registrationError network error code when registration was denied, 0 = none
 */
public record NetworkInfo(
        int registrationState,
        String providerId,
        String providerName,
        int dataClass,
        String accessPointName,
        int registrationError) {

    public boolean registered() {
        return registrationState >= 3 && registrationState <= 5;
    }
}
