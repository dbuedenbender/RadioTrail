package io.github.dbuedenbender.radiotrail.service;

/** A long-running application component with a uniform start/stop lifecycle. */
public interface ManagedService {

    void start();

    void stop();
}
