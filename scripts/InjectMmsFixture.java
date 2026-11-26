import android.app.PendingIntent;
import android.os.IBinder;
import android.telephony.SmsMessage;

public final class InjectMmsFixture {
    public static void main(String[] args) throws Exception {
        byte[] pdu = new byte[args[0].length() / 2];
        for (int index = 0; index < pdu.length; index++) {
            pdu[index] = (byte) Integer.parseInt(args[0].substring(index * 2, index * 2 + 2), 16);
        }
        SmsMessage message = SmsMessage.createFromPdu(pdu, SmsMessage.FORMAT_3GPP);
        if (message == null || message.getMessageClass() != SmsMessage.MessageClass.CLASS_1) {
            throw new IllegalArgumentException("Expected a class-1 GSM fixture");
        }

        // This privileged test helper runs only inside the disposable emulator.
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
            .getMethod("getService", String.class).invoke(null, "isms");
        Class<?> stub = Class.forName("com.android.internal.telephony.ISms$Stub");
        Object sms = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class.forName("com.android.internal.telephony.ISms")
            .getMethod("injectSmsPduForSubscriber", int.class, byte[].class, String.class, PendingIntent.class)
            .invoke(sms, Integer.parseInt(args[1]), pdu, SmsMessage.FORMAT_3GPP, null);
    }
}
