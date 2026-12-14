package io.github.dbuedenbender.radiotrail.bluetooth;

/** Reads device information over a GATT connection. The Windows implementation is {@link GattReader#read}. */
@FunctionalInterface
public interface GattSource {

    GattReader.GattInfo read(long address, boolean randomAddress) throws InterruptedException;
}
