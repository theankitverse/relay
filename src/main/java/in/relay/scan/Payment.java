package in.relay.scan;

import java.net.URLDecoder;
import java.util.*;
import java.math.BigDecimal;

final class Payment {
    final String id, amount;
    final boolean mobile;
    // Only the separate number-entry screen can originate a mobile payment.
    // A VPA local part, QR phone field or contact is never used as a number.
    static Payment byNumber(String number){
        return new Payment(number,"",true);
    }
    Payment withAmount(String value){
        checkAmount(value);
        return mobile?new Payment(id,value,true):new Payment(id,value);
    }
    private Payment(String number,String value,boolean viaMobile){
        if(!viaMobile || !number.matches("[6-9][0-9]{9}"))
            throw new IllegalArgumentException("Use a 10-digit Indian mobile number without +91 or spaces.");
        mobile=true;
        id=number;
        amount=value;
        if(!amount.isEmpty())checkAmount(amount);
    }
    static final String DASH_ERROR="This ID contains a lookalike dash. Verify the exact address with the recipient and type it manually using the standard - key.";
    static final String ENCODING_ERROR="The QR contains a nested escape in the UPI ID. Verify the address and enter it manually.";
    Payment(String id, String amount) {
        if(id.length()>160)throw new IllegalArgumentException("UPI ID exceeds the phone reply limit.");
        if(id.matches("(?s).*[‐‑‒–—―−﹣－].*"))throw new IllegalArgumentException(DASH_ERROR);
        if(id.contains("%"))throw new IllegalArgumentException(ENCODING_ERROR);
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}@[A-Za-z0-9][A-Za-z0-9.-]{0,63}"))
            throw new IllegalArgumentException("Check the UPI ID. Use the format name@bank.");
        mobile=false;
        this.id = id;
        this.amount = amount;
        if (!amount.isEmpty()) checkAmount(amount);
    }
    static void checkAmount(String value) {
        if (!value.matches("[0-9]{1,9}([.][0-9]{1,2})?") || new BigDecimal(value).signum() <= 0)
            throw new IllegalArgumentException("Enter a positive rupee amount with up to two decimal places.");
    }
    static Payment parse(String raw) {
        if (raw != null) raw=raw.trim();
        if (raw == null || raw.length()>4096 || !raw.regionMatches(true,0,"upi://pay?",0,10) || raw.contains("#"))
            throw new IllegalArgumentException("Scan a standard UPI payment QR.");
        Map<String,String> fields = new HashMap<>();
        for (String item : raw.substring(10).split("&")) {
            if (item.isEmpty()) continue;
            String[] pair = item.split("=",2);
            if (pair.length!=2) throw new IllegalArgumentException();
            String key = decode(pair[0]).toLowerCase(Locale.ROOT);
            if (fields.put(key,decode(pair[1]))!=null) throw new IllegalArgumentException();
        }
        if (!"INR".equalsIgnoreCase(fields.getOrDefault("cu","INR")) || !fields.getOrDefault("mam","").matches("(?:0+(?:[.]0{1,2})?)?")
                || fields.containsKey("recur") || fields.containsKey("mandate"))
            throw new IllegalArgumentException();
        String amount=fields.getOrDefault("am","").trim();
        if(amount.matches("0+(?:[.]0{1,2})?"))amount="";
        return new Payment(fields.getOrDefault("pa",""),amount);
    }
    private static String decode(String value) {
        try { return URLDecoder.decode(value,"UTF-8"); }
        catch(java.io.UnsupportedEncodingException e) { throw new AssertionError(e); }
    }
}
