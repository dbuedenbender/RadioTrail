package io.github.dbuedenbender.radiotrail.winrt;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.Guid.IID;
import com.sun.jna.platform.win32.Guid.REFIID;
import com.sun.jna.ptr.ByteByReference;
import com.sun.jna.ptr.DoubleByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.ptr.ShortByReference;
import java.util.function.Consumer;

/**
 * Helpers for WinRT via JNA, without .NET: activation and factories, HSTRING, IReference, IVector(View), IBuffer,
 * IClosable and waiting on IAsyncOperation. vtable slots: IInspectable occupies 0-5.
 * All calls on the same thread that called {@link #initialize()}.
 */
public final class WinRt {

    public interface Combase extends Library {
        Combase INSTANCE = Native.load("combase", Combase.class);

        int RoInitialize(int initType);

        void RoUninitialize();

        int WindowsCreateString(WString sourceString, int length, PointerByReference string);

        int WindowsDeleteString(Pointer string);

        Pointer WindowsGetStringRawBuffer(Pointer string, IntByReference length);

        int RoGetActivationFactory(Pointer activatableClassId, Pointer iid, PointerByReference factory);

        int RoActivateInstance(Pointer activatableClassId, PointerByReference instance);
    }

    private static final IID IID_IAsyncInfo = new IID("{00000036-0000-0000-C000-000000000046}");
    private static final IID IID_IClosable = new IID("{30D5A829-7FA4-4026-83BB-D75BAE4EA99E}");
    private static final IID IID_IBufferByteAccess = new IID("{905A0FEF-BC53-11DF-8C49-001E4FC686DA}");
    private static final int RO_INIT_MULTITHREADED = 1;
    private static final int RPC_E_CHANGED_MODE = 0x80010106;
    /** HRESULT_FROM_WIN32(ERROR_TIMEOUT) */
    public static final int ERROR_TIMEOUT = 0x800705B4;
    private static final int IREFERENCE_VALUE = 6;
    private static final int VIEW_GET_AT = 6;
    private static final int VIEW_SIZE = 7;
    private static final int BUFFER_LENGTH = 7;
    private static final int BUFFER_BYTE_ACCESS = 3;
    private static final int CLOSABLE_CLOSE = 6;
    private static final int ASYNC_OPERATION_GET_RESULTS = 8;
    private static final int ASYNC_INFO_STATUS = 7;
    private static final int ASYNC_INFO_ERROR_CODE = 8;
    private static final int ASYNC_INFO_CANCEL = 9;
    private static final int ASYNC_INFO_CLOSE = 10;
    private static final int ASYNC_STARTED = 0;
    private static final int ASYNC_COMPLETED = 1;

    private WinRt() {
    }

    /** @return true if {@link #uninitialize()} must be called later */
    public static boolean initialize() {
        int hr = Combase.INSTANCE.RoInitialize(RO_INIT_MULTITHREADED);
        if (hr < 0 && hr != RPC_E_CHANGED_MODE) {
            throw new IllegalStateException(I18n.format("RoInitialize (0x%08X)", hr));
        }
        return hr >= 0;
    }

    public static void uninitialize() {
        Combase.INSTANCE.RoUninitialize();
    }

    /** Creates an instance of the runtime class and returns the requested interface. */
    public static ComPtr activate(String className, IID iid) {
        PointerByReference name = createString(className);
        PointerByReference instance = new PointerByReference();
        try {
            check(Combase.INSTANCE.RoActivateInstance(name.getValue(), instance), "RoActivateInstance");
        } finally {
            Combase.INSTANCE.WindowsDeleteString(name.getValue());
        }
        ComPtr inspectable = new ComPtr(instance.getValue());
        try {
            ComPtr result = query(inspectable, iid);
            if (result == null) {
                throw new IllegalStateException("QueryInterface " + iid.toGuidString());
            }
            return result;
        } finally {
            inspectable.Release();
        }
    }

    /** Static interface of a runtime class; null if the class does not exist. */
    public static ComPtr factory(String className, IID iid) {
        PointerByReference name;
        try {
            name = createString(className);
        } catch (IllegalStateException e) {
            return null;
        }
        try {
            PointerByReference factory = new PointerByReference();
            iid.write();
            int hr = Combase.INSTANCE.RoGetActivationFactory(name.getValue(), iid.getPointer(), factory);
            return hr < 0 || factory.getValue() == null ? null : new ComPtr(factory.getValue());
        } finally {
            Combase.INSTANCE.WindowsDeleteString(name.getValue());
        }
    }

    private static PointerByReference createString(String text) {
        PointerByReference string = new PointerByReference();
        check(Combase.INSTANCE.WindowsCreateString(new WString(text), text.length(), string), "WindowsCreateString");
        return string;
    }

    private static void check(int hr, String what) {
        if (hr < 0) {
            throw new IllegalStateException(I18n.format("%s (0x%08X)", what, hr));
        }
    }

    /** Object property; null if the call fails or returns null. The caller releases it. */
    public static ComPtr object(ComPtr owner, int slot, Object... args) {
        PointerByReference p = new PointerByReference();
        Object[] full = new Object[args.length + 1];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = p;
        return COMUtils.SUCCEEDED(owner.call(slot, full)) && p.getValue() != null ? new ComPtr(p.getValue()) : null;
    }

    public static ComPtr query(ComPtr object, IID iid) {
        PointerByReference p = new PointerByReference();
        return COMUtils.SUCCEEDED(object.QueryInterface(new REFIID(iid), p)) && p.getValue() != null
                ? new ComPtr(p.getValue()) : null;
    }

    /** HSTRING property; null on error, "" for an empty string. */
    public static String string(ComPtr owner, int slot) {
        PointerByReference string = new PointerByReference();
        if (COMUtils.FAILED(owner.call(slot, string))) {
            return null;
        }
        if (string.getValue() == null) {
            return "";
        }
        try {
            IntByReference length = new IntByReference();
            Pointer raw = Combase.INSTANCE.WindowsGetStringRawBuffer(string.getValue(), length);
            return raw == null ? "" : new String(raw.getCharArray(0, length.getValue()));
        } finally {
            Combase.INSTANCE.WindowsDeleteString(string.getValue());
        }
    }

    /** 32-bit value (int, enum, flags); null on error. */
    public static Integer int32(ComPtr owner, int slot) {
        IntByReference value = new IntByReference();
        return COMUtils.SUCCEEDED(owner.call(slot, value)) ? value.getValue() : null;
    }

    /** Signed 16-bit value; null on error. */
    public static Integer int16(ComPtr owner, int slot) {
        ShortByReference value = new ShortByReference();
        return COMUtils.SUCCEEDED(owner.call(slot, value)) ? (int) value.getValue() : null;
    }

    /** 64-bit value (e.g. Bluetooth address); null on error. */
    public static Long int64(ComPtr owner, int slot) {
        LongByReference value = new LongByReference();
        return COMUtils.SUCCEEDED(owner.call(slot, value)) ? value.getValue() : null;
    }

    /** WinRT Boolean (1 byte); null on error. */
    public static Boolean bool(ComPtr owner, int slot) {
        ByteByReference value = new ByteByReference();
        return COMUtils.SUCCEEDED(owner.call(slot, value)) ? value.getValue() != 0 : null;
    }

    /** Byte property (e.g. AD type); null on error. */
    public static Integer uint8(ComPtr owner, int slot) {
        ByteByReference value = new ByteByReference();
        return COMUtils.SUCCEEDED(owner.call(slot, value)) ? value.getValue() & 0xFF : null;
    }

    /** GUID property as 16 bytes in Windows memory layout. */
    public static byte[] guid(ComPtr owner, int slot) {
        Memory guid = new Memory(16);
        guid.clear();
        owner.call(slot, guid);
        return guid.getByteArray(0, 16);
    }

    /** IReference&lt;Int16&gt; property; null if the value is missing. */
    public static Integer refShort(ComPtr owner, int slot) {
        ComPtr ref = object(owner, slot);
        if (ref == null) {
            return null;
        }
        try {
            return int16(ref, IREFERENCE_VALUE);
        } finally {
            ref.Release();
        }
    }

    /** IReference&lt;Int32&gt; property; null if the value is missing. */
    public static Integer refInt(ComPtr owner, int slot) {
        ComPtr ref = object(owner, slot);
        if (ref == null) {
            return null;
        }
        try {
            return int32(ref, IREFERENCE_VALUE);
        } finally {
            ref.Release();
        }
    }

    /** IReference&lt;Int64&gt; property; null if the value is missing. */
    public static Long refLong(ComPtr owner, int slot) {
        ComPtr ref = object(owner, slot);
        if (ref == null) {
            return null;
        }
        try {
            return int64(ref, IREFERENCE_VALUE);
        } finally {
            ref.Release();
        }
    }

    /** IReference&lt;Double&gt; property; null if the value is missing. */
    public static Double refDouble(ComPtr owner, int slot) {
        ComPtr ref = object(owner, slot);
        if (ref == null) {
            return null;
        }
        try {
            DoubleByReference value = new DoubleByReference();
            return COMUtils.SUCCEEDED(ref.call(IREFERENCE_VALUE, value)) ? value.getValue() : null;
        } finally {
            ref.Release();
        }
    }

    /** Contents of an IBuffer property; null on error. */
    public static byte[] bytes(ComPtr owner, int slot) {
        ComPtr buffer = object(owner, slot);
        if (buffer == null) {
            return null;
        }
        try {
            Integer length = int32(buffer, BUFFER_LENGTH);
            if (length == null || length <= 0) {
                return length == null ? null : new byte[0];
            }
            ComPtr access = query(buffer, IID_IBufferByteAccess);
            if (access == null) {
                return null;
            }
            try {
                PointerByReference data = new PointerByReference();
                return COMUtils.SUCCEEDED(access.call(BUFFER_BYTE_ACCESS, data)) && data.getValue() != null
                        ? data.getValue().getByteArray(0, length) : null;
            } finally {
                access.Release();
            }
        } finally {
            buffer.Release();
        }
    }

    /**
     * Iterates over an IVector or IVectorView property (GetAt and Size are at slots 6 and 7 in both);
     * each element is released after {@code action}.
     */
    public static void forEach(ComPtr owner, int slot, Consumer<ComPtr> action) {
        ComPtr view = object(owner, slot);
        if (view == null) {
            return;
        }
        try {
            Integer size = int32(view, VIEW_SIZE);
            for (int i = 0; size != null && i < size; i++) {
                ComPtr element = object(view, VIEW_GET_AT, i);
                if (element != null) {
                    try {
                        action.accept(element);
                    } finally {
                        element.Release();
                    }
                }
            }
        } finally {
            view.Release();
        }
    }

    /** IClosable.Close, e.g. to disconnect; does nothing without IClosable. */
    public static void close(ComPtr object) {
        ComPtr closable = query(object, IID_IClosable);
        if (closable != null) {
            closable.call(CLOSABLE_CLOSE);
            closable.Release();
        }
    }

    /**
     * Calls an asynchronous method and waits for the result.
     *
     * @param args arguments before the output parameter (the IAsyncOperation)
     * @return result object (to be released by the caller) or null on error or timeout
     */
    public static ComPtr await(ComPtr owner, int slot, long timeoutMillis, Object... args) throws InterruptedException {
        ComPtr operation = object(owner, slot, args);
        if (operation == null) {
            return null;
        }
        try {
            return awaitResult(operation, timeoutMillis, null);
        } finally {
            operation.Release();
        }
    }

    /**
     * Waits by polling IAsyncInfo.Status, so no Completed delegate is needed.
     * On timeout or interruption the operation is cancelled.
     *
     * @param errorCode receives the error code on failure (timeout: {@link #ERROR_TIMEOUT}); may be null
     * @return result object (to be released by the caller) or null
     */
    public static ComPtr awaitResult(ComPtr operation, long timeoutMillis, IntByReference errorCode)
            throws InterruptedException {
        ComPtr info = query(operation, IID_IAsyncInfo);
        if (info == null) {
            return null;
        }
        try {
            IntByReference status = new IntByReference(ASYNC_STARTED);
            long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
            while (true) {
                info.call(ASYNC_INFO_STATUS, status);
                if (status.getValue() != ASYNC_STARTED) {
                    break;
                }
                if (System.nanoTime() > deadline) {
                    info.call(ASYNC_INFO_CANCEL);
                    setError(errorCode, ERROR_TIMEOUT);
                    return null;
                }
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    info.call(ASYNC_INFO_CANCEL);
                    throw e;
                }
            }
            if (status.getValue() != ASYNC_COMPLETED) {
                IntByReference error = new IntByReference();
                info.call(ASYNC_INFO_ERROR_CODE, error);
                setError(errorCode, error.getValue() != 0 ? error.getValue() : ERROR_TIMEOUT);
                return null;
            }
            ComPtr result = object(operation, ASYNC_OPERATION_GET_RESULTS);
            setError(errorCode, 0);
            return result;
        } finally {
            info.call(ASYNC_INFO_CLOSE);
            info.Release();
        }
    }

    private static void setError(IntByReference holder, int value) {
        if (holder != null) {
            holder.setValue(value);
        }
    }
}
