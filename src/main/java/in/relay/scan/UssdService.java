package in.relay.scan;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;
import java.util.function.Consumer;

public final class UssdService extends AccessibilityService {
    private static final String PHONE="com.android.phone";
    private static final int MASK=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED |
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_VIEW_CLICKED;
    static final String REJECTED="The phone field matched, but *99# rejected the UPI ID. No amount was sent. Close the phone dialog. If manual entry also fails, check with your bank or carrier.";
    static final String MANUAL="Assistant stopped. Check the phone prompt and continue manually or cancel. Verify your bank status before retrying.";
    static final String HANDOFF="Assistant finished. Check the bank’s payee and amount before entering your PIN. Relay cannot check the payment result.";
    private static UssdService bound;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MenuFlow flow;
    private Consumer<String> report;
    private boolean verifyingId;
    private String fieldCheck;
    static boolean checkField(String address,Consumer<String> report){
        String validated=new Payment(address,"").id;
        if(!arm(MenuFlow.probe(SystemClock.elapsedRealtime()),report))return false;
        bound.fieldCheck=validated;
        return true;
    }
    private long started;
    private int lastSent=-1;
    private long nextInspect;
    private int scheduledWindow=-1;
    private String diagnostic;
    private final Runnable timeout=()->finish(MANUAL);
    private void note(String reason){
        if(flow!=null && flow.testing() && !reason.equals(diagnostic)){
            diagnostic=reason;

        }
    }

    static boolean connected(){return bound!=null;}
    static boolean running(){return connected() && bound.flow!=null;}
    static void cancel(){if(running())bound.finish(MANUAL);}
    static boolean begin(Payment payment,Consumer<String> status){
        return arm(new MenuFlow(payment,SystemClock.elapsedRealtime()),status);
    }
    static boolean testMobile(Consumer<String> status){
        return arm(MenuFlow.mobileProbe(SystemClock.elapsedRealtime()),status);
    }
    static boolean testMenus(Consumer<String> status){
        return arm(MenuFlow.probe(SystemClock.elapsedRealtime()),status);
    }
    private static boolean arm(MenuFlow session, Consumer<String> status){
        if(!connected() || running() || !bound.unlocked())return false;
        bound.verifyingId=false;
        bound.fieldCheck=null;
        bound.flow=session;
        bound.diagnostic=null;
        bound.note("Waiting for phone menu");
        bound.report=status;
        bound.lastSent=-1;
        bound.nextInspect=0;
        bound.scheduledWindow=-1;
        bound.started=SystemClock.uptimeMillis();
        bound.listen(true);
        bound.handler.postDelayed(bound.timeout,MenuFlow.STEP_LIMIT);
        return true;
    }
    private String stageLabel(MenuFlow.Step step){
        switch(step){
            case HOME:return "the main menu";
            case METHOD:return "payment method selection";
            case ADDRESS:return "recipient entry";
            case AMOUNT:return "amount entry";
            default:return "the bank handoff";
        }
    }
    private boolean unlocked(){
        return !getSystemService(KeyguardManager.class).isKeyguardLocked()
            && getSystemService(PowerManager.class).isInteractive();
    }
    private void listen(boolean enabled){
        AccessibilityServiceInfo info=getServiceInfo();
        if(info!=null){
            info.eventTypes=enabled?MASK:0;
            setServiceInfo(info);
        }
    }
    private void finish(String message){
        if(flow==null)return;
        if(fieldCheck!=null){
            if(!message.startsWith("ID check"))message="ID check stopped. No address submitted by Relay. Cancel the phone dialog.";
            fieldCheck=null;
        }else if(flow.testing()){
            message=flow.reachedAddress()?"Menu test passed. Reached the "+(flow.mobile?"mobile number":"UPI ID")+" prompt. No payment details sent. Close any remaining phone dialog.":
                    "Menu test stopped. "+diagnostic+". No payment details sent. Cancel any remaining phone dialog.";

        }
        verifyingId=false;
        flow.stop();
        flow=null;
        handler.removeCallbacksAndMessages(null);
        Consumer<String> callback=report;
        report=null;
        listen(false);
        if(callback!=null)callback.accept(message);
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        bound=this;
        listen(false);
    }
    @Override public void onInterrupt(){finish(MANUAL);}
    private void disconnected(){
        if(bound==this)bound=null;
        finish(MANUAL);
    }
    @Override public boolean onUnbind(Intent i){disconnected();return super.onUnbind(i);}
    @Override public void onDestroy(){disconnected();super.onDestroy();}

    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(flow==null || !PHONE.contentEquals(safe(event.getPackageName())) ||
            event.getEventTime()<started)return;
        try{
            if(event.isPassword() || !unlocked() || flow.expired(SystemClock.elapsedRealtime())){
                finish(MANUAL);
                return;
            }
            int window=event.getWindowId();
            if(event.getEventType()==AccessibilityEvent.TYPE_VIEW_CLICKED){
                // Cancel immediately on a user action in the dialog other than our own Send.
                AccessibilityNodeInfo source=event.getSource();
                if(source!=null && ("android:id/button2".equals(source.getViewIdResourceName())
                    || ("android:id/button1".equals(source.getViewIdResourceName()) && lastSent!=window)))
                    finish(MANUAL);
                return;
            }
            // Coalesce bursts from the same window while a dialog settles.
            if(window<0 || window==scheduledWindow)return;
            scheduledWindow=window;
            MenuFlow current=flow;
            handler.postDelayed(()->{
                if(flow!=current || scheduledWindow!=window)return;
                scheduledWindow=-1;
                try{ inspect(window); }catch(RuntimeException e){finish(MANUAL);}
            },Math.max(160L,nextInspect-SystemClock.uptimeMillis()));
        }catch(RuntimeException e){finish(MANUAL);}
    }

    private static String safe(CharSequence value){return value==null?"":value.toString();}
    private static AccessibilityNodeInfo one(AccessibilityNodeInfo root,String id){
        List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(id);
        if(nodes.size()!=1)return null;
        AccessibilityNodeInfo node=nodes.get(0);
        return node.getWindowId()==root.getWindowId() && node.isVisibleToUser()
                && PHONE.equals(safe(node.getPackageName())) ? node:null;
    }
    private boolean usable(AccessibilityNodeInfo node){
        return node!=null && node.isEnabled() && !node.isPassword()
            && (android.os.Build.VERSION.SDK_INT<34 || !node.isAccessibilityDataSensitive());
    }
    static boolean rejectedId(String text){
        String s=text.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+"," ");
        return !s.contains("pin") && !s.contains("otp") &&
                s.matches(".*(?:(?:invalid|not (?:a )?valid) (?:upi[ -]?id|vpa|virtual payment address)|(?:upi[ -]?id|vpa) (?:is )?(?:invalid|not valid|not found|not registered|does not exist))\\b.*");
    }
    static boolean exactId(String expected,CharSequence displayed){
        return displayed!=null && !expected.isEmpty() && expected.contentEquals(displayed);
    }
    private void inspect(int window){
        if(verifyingId)return;
        if(!unlocked() || flow.expired(SystemClock.elapsedRealtime())){finish(MANUAL);return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null || window!=root.getWindowId() || !PHONE.equals(safe(root.getPackageName())))return;
        note("Phone window detected");
        // Match AOSP or HyperOS phone menus, never generic editable views.
        AccessibilityNodeInfo message=one(root,"android:id/message");
        AccessibilityNodeInfo miui=one(root,PHONE+":id/ussd_message");
        if(message!=null && miui!=null){note("Ambiguous phone dialog");finish(MANUAL);return;}
        if(message==null)message=miui;
        AccessibilityNodeInfo send=one(root,"android:id/button1");
        if(flow.stage()==MenuFlow.Step.AMOUNT && usable(message) && !message.isEditable()
                && rejectedId(safe(message.getText()))){
            finish(flow.mobile?"The mobile lookup failed. Verify the recipient’s registered number. No amount was sent.":REJECTED);
            return;
        }
        if(message==null || send==null)return; // intermediate progress dialog
        AccessibilityNodeInfo cancel=one(root,"android:id/button2");
        note("Checking phone controls");
        if(!usable(message) || message.isEditable() || !usable(send) || !send.isClickable()
                || !"send".equalsIgnoreCase(safe(send.getText()).trim()) || cancel==null
                || !"cancel".equalsIgnoreCase(safe(cancel.getText()).trim())){
            finish(MANUAL);return;
        }
        note("Checking English menu");
        String prompt=safe(message.getText());
        if(flow.testing() && prompt!=null){
            String normalized=prompt.toLowerCase(java.util.Locale.ROOT);
            if(normalized.contains("send money") && normalized.contains("check balance"))note("Main menu visible");
            if(normalized.contains("upi id") && normalized.contains("mobile"))note("Method menu visible");
        }
        MenuFlow.Step before=flow.stage();
        String reply=flow.next(prompt,window,SystemClock.elapsedRealtime());
        if(reply==null){
            if(flow.reachedAddress() && fieldCheck!=null){
                compareOnly(root,message,cancel,prompt);
            }else if(flow.reachedAddress()){
                if(usable(cancel) && cancel.isClickable() && message.refresh() && prompt.equals(safe(message.getText())))
                    cancel.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                finish(MANUAL);
            }else if(flow.stage()==MenuFlow.Step.END){
                note("Unrecognised or unexpected menu");
                if(before==MenuFlow.Step.REMARKS && prompt.toLowerCase(java.util.Locale.ROOT).contains("pin"))
                    finish(HANDOFF);
                else finish("Unrecognised prompt during "+stageLabel(before)+". Automation stopped. Cancel if unsure.");
            }
            return;
        }
        if(flow.testing() && ((before!=MenuFlow.Step.HOME && before!=MenuFlow.Step.METHOD)
                || !reply.matches("[1-9]"))){finish(MANUAL);return;}
        note("Checking reply field");
        // Never touch an input unless the non-editable prompt matched the expected step.
        AccessibilityNodeInfo edit=one(root,PHONE+":id/input_field");
        if(edit!=null && !edit.isFocused() && usable(edit) && edit.isEditable()){
            note("Reply field not focused");
        }
        if(!usable(edit) || !edit.isEditable() || !edit.isFocused()
                || (!edit.isShowingHintText() && !safe(edit.getText()).isEmpty())){
            finish(MANUAL);return;
        }
        note("Checking menu selection");
        Bundle args=new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,reply);
        if(!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)){
            note("Phone rejected text action");
            finish(MANUAL);return;
        }
        if(before==MenuFlow.Step.ADDRESS){
            report.accept(flow.mobile?"Checking the mobile number…":"Checking the exact UPI ID in the phone field…");
            // Some keyboards and OEM filters apply changes after ACTION_SET_TEXT returns.
            // Re-resolve the same controls in the same dialog before submitting the address.
            final MenuFlow session=flow;
            final AccessibilityNodeInfo original=message;
            verifyingId=true;
            handler.postDelayed(()->{
                if(flow!=session || !verifyingId)return;
                verifyingId=false;
                try{
                    AccessibilityNodeInfo live=getRootInActiveWindow();
                    if(live==null || !live.equals(root) || live.getWindowId()!=window ||
                            !PHONE.equals(safe(live.getPackageName())) || !unlocked() ||
                            session.expired(SystemClock.elapsedRealtime())){
                        finish(MANUAL);return;
                    }
                    AccessibilityNodeInfo msg=one(live,original.getViewIdResourceName());
                    AccessibilityNodeInfo input=one(live,PHONE+":id/input_field");
                    AccessibilityNodeInfo button=one(live,"android:id/button1");
                    if(!usable(msg) || msg.isEditable() || !msg.equals(original) ||
                            !msg.refresh() || !prompt.equals(safe(msg.getText())) ||
                            !usable(input) || !input.equals(edit) || !input.refresh() ||
                            !usable(input) || !input.isEditable() || !input.isFocused() ||
                            !usable(button) || !button.equals(send)){
                        finish(MANUAL);return;
                    }
                    if(!exactId(reply,input.getText())){
                        finish(compareResult(reply,input.getText())+" Relay did not submit it. Cancel the phone dialog.");
                        return;
                    }
                    submit(live,msg,input,button,prompt,reply,window);
                }catch(RuntimeException e){finish(MANUAL);}
            },350);
            return;
        }
        submit(root,message,edit,send,prompt,reply,window);
    }
    static String compareResult(String expected,CharSequence actual){
        if(actual==null || actual.length()==0)return "ID check inconclusive. The phone field was empty or unavailable.";
        if(exactId(expected,actual))return "ID check passed. All "+expected.length()+" characters match. No spaces or line breaks. Bank acceptance was not tested.";
        int i=0;
        while(i<actual.length() && i<expected.length() && actual.charAt(i)==expected.charAt(i))i++;
        boolean space=i<actual.length() && (Character.isWhitespace(actual.charAt(i)) || Character.isSpaceChar(actual.charAt(i)));
        return "ID check failed. "+(space?"Unexpected whitespace":"First difference")+" at character "+(i+1)+".";
    }

    // Separate from the submission path. The probe has no amount, returns no ID
    // reply, and reaches END before this method is called. Only Cancel is used.
    private void compareOnly(AccessibilityNodeInfo root,AccessibilityNodeInfo message,
                             AccessibilityNodeInfo cancel,String prompt){
        if(!flow.testing() || !flow.reachedAddress() || flow.stage()!=MenuFlow.Step.END
                || !usable(cancel) || !cancel.isClickable()){finish(MANUAL);return;}
        AccessibilityNodeInfo input=one(root,PHONE+":id/input_field");
        if(!usable(input) || !input.isFocused() || !input.isEditable() ||
                (!input.isShowingHintText() && !safe(input.getText()).isEmpty())){
            finish(MANUAL);return;
        }
        MenuFlow session=flow;
        verifyingId=true;
        Bundle args=new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,fieldCheck);
        if(!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)){finish(MANUAL);return;}
        handler.postDelayed(()->{
            if(flow!=session || fieldCheck==null)return;
            try{
                if(!unlocked() || session.expired(SystemClock.elapsedRealtime()) || !root.equals(getRootInActiveWindow())
                        || !message.refresh() || !usable(message) || !prompt.equals(safe(message.getText()))
                        || !input.refresh() || !usable(input) || !input.isEditable() || !input.isFocused()){
                    finish(MANUAL);return;
                }
                String result=compareResult(fieldCheck,input.getText());
                if(cancel.refresh() && usable(cancel) && "android:id/button2".equals(cancel.getViewIdResourceName())
                        && "cancel".equalsIgnoreCase(safe(cancel.getText()).trim()))cancel.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                finish(result+" Relay did not submit the ID. Cancel any remaining dialog.");
            }catch(RuntimeException ex){finish(MANUAL);}
        },500);
    }

    private void submit(AccessibilityNodeInfo root,AccessibilityNodeInfo message,
                        AccessibilityNodeInfo edit,AccessibilityNodeInfo send,
                        String prompt,String reply,int window){
        if(flow.testing() && (!reply.matches("[1-9]") ||
                (flow.stage()!=MenuFlow.Step.METHOD && flow.stage()!=MenuFlow.Step.ADDRESS))){
            finish(MANUAL);return;
        }
        if(!message.refresh() || !prompt.equals(safe(message.getText()))
                || !edit.refresh() || !usable(edit) || !reply.equals(safe(edit.getText()))
                || !send.refresh() || !usable(send) || !send.isClickable()
                || !"send".equalsIgnoreCase(safe(send.getText()).trim()) || !unlocked()){
            finish(MANUAL);return;
        }
        note("Verifying active dialog");
        AccessibilityNodeInfo current=getRootInActiveWindow();
        if(current==null || !root.equals(current) || flow.expired(SystemClock.elapsedRealtime())){
            finish(MANUAL);return;
        }
        note("Submitting menu number");
        // HyperOS keeps the outgoing menu visible during its dismissal animation.
        nextInspect=SystemClock.uptimeMillis()+500;
        lastSent=window;
        boolean done=flow.stage()==MenuFlow.Step.END;
        if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish(MANUAL);return;}
        if(done){finish(HANDOFF);return;}
        note("Waiting for next menu");
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout,Math.min(MenuFlow.STEP_LIMIT,
            Math.max(0,MenuFlow.LIMIT-(SystemClock.uptimeMillis()-started))));
        switch(flow.stage()){
            case METHOD: report.accept(flow.mobile?"Selecting Mobile No.…":"Selecting UPI ID…");break;
            case ADDRESS: report.accept(flow.testing()?"Checking the recipient prompt…":"Waiting for the recipient prompt…");break;
            case AMOUNT: report.accept("Phone field matched exactly. Recipient submitted. Waiting for the amount prompt…");break;
            case REMARKS: report.accept("Amount sent. Waiting for the bank…");break;
            default: break;
        }
    }
}
