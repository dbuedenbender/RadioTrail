package io.github.dbuedenbender.radiotrail.winrt;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.Unknown;
import com.sun.jna.platform.win32.WinNT.HRESULT;

/** COM/WinRT interface pointer; methods are called via their vtable slot. */
public final class ComPtr extends Unknown {

    public ComPtr(Pointer p) {
        super(p);
    }

    public HRESULT call(int index, Object... args) {
        Object[] full = new Object[args.length + 1];
        full[0] = getPointer();
        System.arraycopy(args, 0, full, 1, args.length);
        return (HRESULT) _invokeNativeObject(index, full, HRESULT.class);
    }
}
