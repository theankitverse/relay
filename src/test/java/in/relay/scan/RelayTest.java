package in.relay.scan;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RelayTest {
    private Button find(View v,String label){
        if(v instanceof Button && label.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                Button found=find(group.getChildAt(i),label);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void sampleIsLocalOnly(){
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            assertNotNull(find(a.page,"Set up *99# assistant"));
            a.accept("upi://pay?pa=demo%40example&am=42.50");
            assertNull(find(a.page,"Use manual dialler"));
            assertNull(find(a.page,"Set up *99# assistant"));
            find(a.page,"Rehearse without calling").performClick();
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            String s=Shadows.shadowOf(dialog).getMessage().toString();
            assertTrue(s.contains("Automation stops here"));
            assertTrue(s.contains("42.50"));
            assertFalse(UssdService.running());
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
    @Test public void disclosureBeforeAssistance(){
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.accept("upi://pay?pa=test@demo&am=15");
            find(a.page,"Set up *99# assistant").performClick();
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(Shadows.shadowOf(dialog).getMessage().toString().contains("Accessibility"));
            assertFalse(UssdService.running());
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
    @Test public void serviceConnectInterruptAndTimeout(){
        var control=Robolectric.buildService(UssdService.class).create();
        UssdService service=control.get();
        service.onServiceConnected();
        try {
            assertTrue(UssdService.connected());
            assertFalse(UssdService.running());
            Payment p=new Payment("sample@demo","50");
            assertTrue(UssdService.begin(p,msg->{}));
            assertFalse(UssdService.begin(p,msg->{}));
            service.onInterrupt();
            assertFalse(UssdService.running());
            assertTrue(UssdService.begin(p,msg->{}));
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61));
            assertFalse(UssdService.running());
        }finally{
            control.destroy();
        }
        assertFalse(UssdService.connected());
    }
    @Test public void onlyConfirmedTransferCallsFixedCode(){
        var control=Robolectric.buildService(UssdService.class).create();
        UssdService service=control.get();
        service.onServiceConnected();
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.getSharedPreferences("settings",0).edit().putBoolean("assistConsent2",true).commit();
            Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CALL_PHONE);
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            a.accept("upi://pay?pa=test@demo&am=12.50");
            assertEquals("12.50",a.reviewAmount.getText().toString());
            assertFalse(UssdService.running());
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            assertEquals(View.GONE,find(a.page,"Use manual dialler").getVisibility());
            find(a.page,"Pay ₹12.50 via *99#").performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(UssdService.running());
            assertEquals("*99#",phone.getOnlyOutgoingCall().address.getSchemeSpecificPart());
            var event=android.view.accessibility.AccessibilityEvent.obtain(
                android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            event.setEventTime(android.os.SystemClock.uptimeMillis());
            event.setPassword(true);
            event.setPackageName("unrelated.app");
            service.onAccessibilityEvent(event);
            assertTrue(UssdService.running());
            event.setPackageName("com.android.phone");
            service.onAccessibilityEvent(event);
            assertFalse(UssdService.running());
        }finally{control.destroy();}
    }
    @Test public void probeNeedsNoRecipientAndStartsOnlyAfterApproval(){
        var control=Robolectric.buildService(UssdService.class).create();
        UssdService service=control.get();
        service.onServiceConnected();
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.getSharedPreferences("settings",0).edit().putBoolean("assistConsent2",true).commit();
            Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CALL_PHONE);
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            find(a.page,"Scanner and test tools").performClick();
            find(a.page,"Test *99# menus only").performClick();
            assertFalse(UssdService.running());
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(UssdService.running());
            assertEquals("*99#",phone.getOnlyOutgoingCall().address.getSchemeSpecificPart());
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(21));
            assertFalse(UssdService.running());
        }finally{control.destroy();}
    }
    @Test public void amountEnteredOnceAndNoAutoCall(){
        var control=Robolectric.buildService(UssdService.class).create();
        control.get().onServiceConnected();
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.getSharedPreferences("settings",0).edit().putBoolean("assistConsent2",true).commit();
            Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CALL_PHONE);
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            a.accept("upi://pay?pa=test%40demo");
            a.reviewAmount.setText("0");
            find(a.page,"Enter amount to continue").performClick();
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            a.reviewAmount.setText("53.25");
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            find(a.page,"Pay ₹53.25 via *99#").performClick();
            assertEquals("*99#",phone.getOnlyOutgoingCall().address.getSchemeSpecificPart());
            assertTrue(UssdService.running());
            find(a.page,"Stop assistant").performClick();
            assertFalse(UssdService.running());
        }finally{control.destroy();}
    }
    @Test public void hyphenatedIdSurvivesAndroidClipboardAndFieldChecks(){
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.accept("upi://pay?pa=Shop%2DAB-12%40demo");
            find(a.page,"More options").performClick();
            find(a.page,"Copy UPI ID").performClick();
            var clip=a.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            assertEquals("Shop-AB-12@demo",clip.getItemAt(0).getText().toString());
            assertTrue(UssdService.exactId("a-b@demo",new android.text.SpannableString("a-b@demo")));
            for(String changed:new String[]{"ab@demo","a–b@demo","a-b@dem","a-b@demo ","a-b@Demo"})
                assertFalse(UssdService.exactId("a-b@demo",changed));
            assertTrue(UssdService.rejectedId("Invalid UPI ID."));
            assertTrue(UssdService.rejectedId("VPA not found"));
            assertFalse(UssdService.rejectedId("Enter amount in Rs."));
        }
    }
    @Test public void checkFieldRequiresConsentAndHasNoPayment(){
        var control=Robolectric.buildService(UssdService.class).create();
        control.get().onServiceConnected();
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.getSharedPreferences("settings",0).edit().putBoolean("assistConsent2",true).commit();
            Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CALL_PHONE);
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            a.accept("upi://pay?pa=sample-1@demo");
            find(a.page,"More options").performClick();
            find(a.page,"Check ID without sending").performClick();
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            var dialog=ShadowAlertDialog.getLatestAlertDialog();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("*99#",phone.getOnlyOutgoingCall().address.getSchemeSpecificPart());
            assertTrue(UssdService.running());
            assertFalse(UssdService.begin(new Payment("test@example","1"),s->{}));
            find(a.page,"Stop assistant").performClick();
            assertFalse(UssdService.running());
        }finally{control.destroy();}
    }
    @Test public void addressInMultilinePhoneField(){
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            String id="exampleindividual2024-1@samplebank";
            Payment p=Payment.parse("upi://pay?pa="+id.replace("-","%2D").replace("@","%40")+"&am=1");
            MenuFlow f=new MenuFlow(p,0);
            f.next(Rehearsal.HOME,1,100);
            f.next(Rehearsal.METHOD,2,200);
            String response=f.next("Enter UPI ID.\nOr 00.Back",3,300);
            assertEquals(id,response);
            EditText entry=new EditText(c.get());
            entry.setSingleLine(false);
            entry.setTextSize(18);
            c.get().setContentView(entry);
            entry.requestFocus();
            android.os.Bundle b=new android.os.Bundle();
            b.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,response);
            assertTrue(entry.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,b));
            entry.measure(View.MeasureSpec.makeMeasureSpec(220,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            entry.layout(0,0,220,entry.getMeasuredHeight());
            assertEquals(id,entry.getText().toString());
            assertTrue(UssdService.compareResult(id,entry.getText()).contains("passed"));
            for(String ch:new String[]{" ","\n","\u00a0"}){
                assertTrue(UssdService.compareResult(id,id.replace("-",ch+"-")).contains("whitespace"));
            }
            assertTrue(UssdService.compareResult(id,id.replace("-","")).contains("failed"));
            assertTrue(UssdService.compareResult(id,id.substring(0,10)).contains("failed"));
        }
    }
    @Test public void qrFallbackAlwaysRequiresFreshRecipientAndAmount(){
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            a.accept("upi://pay?pa=9000000000%40upi&am=100&phone=9000000000");
            find(a.page,"UPI ID rejected? Use mobile number").performClick();
            EditText field=null;
            for(int i=0;i<a.page.getChildCount();i++)
                if(a.page.getChildAt(i) instanceof EditText)field=(EditText)a.page.getChildAt(i);
            assertNotNull(field);
            assertEquals("",field.getText().toString());
            field.setText("123");
            find(a.page,"Review number").performClick();
            assertNotNull(field.getError());
            field.setText("9000000000");
            find(a.page,"Review number").performClick();
            assertEquals("",a.reviewAmount.getText().toString());
            assertNull(find(a.page,"Copy UPI ID"));
            assertNull(find(a.page,"Check ID without sending"));
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
        }
    }
    @Test public void mobileMenuTestHasNoRecipientOrAmount(){
        var control=Robolectric.buildService(UssdService.class).create();
        control.get().onServiceConnected();
        try(var c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            a.getSharedPreferences("settings",0).edit().putBoolean("assistConsent2",true).commit();
            Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.CALL_PHONE);
            var phone=Shadows.shadowOf(a.getSystemService(android.telecom.TelecomManager.class));
            find(a.page,"Pay by mobile number").performClick();
            find(a.page,"Test mobile menu only").performClick();
            assertTrue(phone.getAllOutgoingCalls().isEmpty());
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("*99#",phone.getOnlyOutgoingCall().address.getSchemeSpecificPart());
            assertTrue(UssdService.running());
            find(a.page,"Stop assistant").performClick();
            assertFalse(UssdService.running());
        }finally{control.destroy();}
    }
    @Test public void rejectedAddressDoesNotIncludePinErrors(){
        assertTrue(UssdService.rejectedId("Invalid UPI ID"));
        assertTrue(UssdService.rejectedId("example is not a valid UPI ID."));
        assertTrue(UssdService.rejectedId("UPI ID is not valid."));
        assertFalse(UssdService.rejectedId("Invalid UPI PIN"));
        assertFalse(UssdService.rejectedId("Enter UPI ID"));
    }
}
