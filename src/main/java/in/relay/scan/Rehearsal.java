package in.relay.scan;

/** Uses only synthetic prompts and the production decision logic. No Android dependencies. */
final class Rehearsal {
    static final String HOME="Welcome to *99#\n1.Send Money\n2.Request Money\n3.Check Balance\n4.My Profile\n5.Pending Requests\n6.Transactions\n7.UPI PIN";
    static final String METHOD="Send Money to\n1.Mobile No.\n3.UPI ID\n4.Saved Beneficiary\n5.IFSC & Account No.";
    static final String[] DIALOGS={HOME,METHOD,"Enter UPI ID","Enter amount in Rs.","Enter remarks (1 to skip)"};
    static String run(Payment p){
        MenuFlow flow=new MenuFlow(p,0);
        String[] labels={"Send Money",p.mobile?"Mobile No.":"UPI ID","Recipient","Amount","Skip remarks"};
        StringBuilder result=new StringBuilder("Local example only. No call or transfer.\n");
        for(int i=0;i<DIALOGS.length;i++){
            String prompt=p.mobile && i==2?"Enter Mobile No.":DIALOGS[i];
            String response=flow.next(prompt,i,i*1000);
            if(response==null)return "Simulation stopped at "+labels[i];
            result.append("\n").append(labels[i]).append("   →   ").append(response);
        }
        return result+"\n\nAutomation stops here. In a real session, check the bank’s payee and amount before entering your PIN in the phone menu.";
    }
}
