package in.relay.scan;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A single, short-lived transfer. No dial strings or replies are accepted from a QR. */
final class MenuFlow {
    static final long LIMIT = 60000, STEP_LIMIT = 20000;
    enum Step { HOME, METHOD, ADDRESS, AMOUNT, REMARKS, END }
    private Step step = Step.HOME;
    private final String id, amount;
    final boolean mobile;
    private final long start;
    private long last;
    private int window = -1;
    private String previous="";
    private static final Pattern OPTION=Pattern.compile(
        "^(?:\\s*)([1-9])(?:[.):-]\\s*|\\s+)(.+?)\\s*$");
    private static final Pattern SECURITY=Pattern.compile(
        "(?:pin|password|passcode|otp|confirm|approv|authori[sz]|collect|debit|cvv|secret|verification|failed|invalid|incorrect|retry|declined|error|cancelled|expired|exceeded|success|proceed|accept|reject|mandate|blocked|beneficiary added)");
    private static final String ADDRESS="(?:upi[ -]?id|vpa|virtual payment address)";
    private static final String ENTER="(?:please |pls )?enter (?:the )?";
    private static final String PERSON="(?:beneficiary|recipient|payee|receiver)(?:'s|s)?";
    private static final String MOBILE="mobile (?:no[.]?|number)";
    private static final Pattern MOBILE_PROMPT=Pattern.compile(
        ENTER+"(?:"+PERSON+" )?(?:10[ -]digit )?"+MOBILE+"(?: of (?:the )?"+PERSON+")? *[.:]?");
    private static final String MONEY="(?:in )?(?:rs[.]?|inr|₹|rupees)";
    private static final String NAME="[a-z][a-z .'-]{0,60}";
    private static final Pattern ADDRESS_LINE=Pattern.compile(
        "(?:upi[ -]?id|vpa|to|sending money to|paying to) *[:=-]? *([a-z0-9._-]+@[a-z0-9.-]+)");
    private boolean amountPrompt(String text){
        if(mobile){
            if(text.contains("@"))return false;
            int split=text.indexOf('\n');
            if(split>0){
                String line=text.substring(0,split);
                if(line.matches("(?:"+MOBILE+"|to|sending money to|paying to) *[:=-]? *[0-9]{10}")){
                    if(!line.endsWith(id))return false;
                    text=text.substring(split+1);
                }
            }
        }
        if(text.contains("@")){
            int split=text.indexOf('\n');
            if(split<0)return false;
            Matcher echoed=ADDRESS_LINE.matcher(text.substring(0,split));
            if(!echoed.matches() || !id.equalsIgnoreCase(echoed.group(1)))return false;
            text=text.substring(split+1);
        }
        return AMOUNT.matcher(text).matches();
    }
    private static final Pattern AMOUNT=Pattern.compile(
        "(?:(?:(?:"+PERSON+" )?name|paying to|sending money to|sending to|to) *[:=-]? *"+NAME+"\\n)?"
        +ENTER+"(?:transfer )?amount(?: to (?:be sent|send|transfer|pay))?(?: *\\(?"+MONEY+"\\)?)?"
        +"(?: to "+NAME+")? *[.:]?");
    private static final Pattern ID=Pattern.compile(ENTER+"(?:"+PERSON+" )?"+ADDRESS+"(?: of (?:the )?"+PERSON+")? *[.:]?");
    private static final Pattern SKIP=Pattern.compile(
        "(?:"+ENTER+")?remarks? *[.:(,-]? *(?:optional[).:, -]*)?(?:or )?\\(? *(?:(?:press|enter|type|send|reply with) )?1(?: to |[.] *)skip(?: remarks?)? *[).:]*");

    // No transaction data exists in a menu test. Even a matched address prompt returns no reply.
    private boolean reachedAddress;
    private MenuFlow(long now,boolean mobile){
        this.mobile=mobile;
        id=null;
        amount=null;
        last=start=now;
    }
    static MenuFlow probe(long now){return new MenuFlow(now,false);}
    static MenuFlow mobileProbe(long now){return new MenuFlow(now,true);}
    private boolean addressPrompt(String text){
        return (mobile?MOBILE_PROMPT:ID).matcher(text.replace('\n',' ')).matches();
    }
    boolean testing(){return id==null;}
    boolean reachedAddress(){return reachedAddress;}

    MenuFlow(Payment p, long now){
        Payment.checkAmount(p.amount);
        if(p.id.length()>160)throw new IllegalArgumentException("UPI ID too long for USSD");
        mobile=p.mobile;
        id=p.id;
        amount=p.amount;
        last=start=now;
    }
    Step stage(){return step;}
    boolean expired(long now){return now<last || now-start>=LIMIT || now-last>=STEP_LIMIT;}
    void stop(){step=Step.END;}
    private String halt(){stop();return null;}

    // The top-level menu also lists a separate UPI PIN maintenance option.
    // Only that exact numbered label can be present alongside the home choices.
    private String menu(String text,boolean home){
        Set<String> numbers=new HashSet<>();
        String target=null;
        boolean companion=false;
        for(String line:text.split("\\n")){
            Matcher m=OPTION.matcher(line);
            if(!m.matches()){
                if(SECURITY.matcher(line).find() || line.contains("?") || line.startsWith("enter "))return null;
                continue;
            }
            String num=m.group(1), label=m.group(2).trim();
            if(!numbers.add(num))return null;
            if(home && label.matches("upi[ -]?pin"))continue;
            if(SECURITY.matcher(label).find())return null;
            boolean byId=label.matches("(?:to |using |via )?"+ADDRESS);
            boolean byNumber=label.matches("(?:to |using |via )?"+MOBILE);
            if(home?label.equals("send money"):(mobile?byNumber:byId)){
                if(target!=null)return null;
                target=num;
            }
            if(mobile && !home){
                if(byId)companion=true;
                continue;
            }
            if(home ? label.matches("request money|check balance|my profile|pending requests")
                    : label.matches("(?:to )?(?:mobile(?: (?:no[.]?|number))?|saved beneficiary|account no[.]? (?:and|&) ifsc)"))
                companion=true;
        }
        return companion ? target:null;
    }

    // Each dialog is used at most once. The adapter abandons the session on any write/click failure.
    String next(String raw,int win,long now){
        if(step==Step.END || expired(now) || win<0 || raw==null || raw.length()>512)return halt();
        String text=raw.toLowerCase(Locale.ROOT).replace('\r','\n').trim()
                .replaceAll("[ \\t]+"," ").replaceAll(" *\\n[ \\n]*","\n");
        // The live *99# prompt can end with a separate navigation hint.
        // Normalize before duplicate comparison on every step, including the preceding method menu.
        text=text.replaceFirst("\\n(?:or )?00[.] *back[.]?$","");
        if(win==window && previous.equals(text))return null;
        if(previous.equals(text) || text.isEmpty())return halt();
        if(step!=Step.HOME && SECURITY.matcher(text).find())return halt();
        if(testing() && step==Step.ADDRESS){
            reachedAddress=addressPrompt(text);
            return halt();
        }
        if(testing() && step!=Step.HOME && step!=Step.METHOD)return halt();
        String result;
        switch(step){
            case HOME: result=menu(text,true); break;
            case METHOD: result=menu(text,false); break;
            case ADDRESS: result=addressPrompt(text)?id:null; break;
            case AMOUNT:
                result=amountPrompt(text)?amount:null;
                break;
            case REMARKS:
                result=SKIP.matcher(text.replace('\n',' ')).matches()?"1":null;
                break;
            default: return halt();
        }
        if(result==null)return halt();
        window=win;
        previous=text;
        last=now;
        step=Step.values()[step.ordinal()+1];
        return result;
    }
}
