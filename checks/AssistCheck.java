package in.relay.scan;

class AssistCheck {
    static int count;
    static void expect(boolean ok){
        count++;
        if(!ok)throw new AssertionError("check "+count);
    }
    static final Payment p=new Payment("demo@example","42.50");
    static MenuFlow at(int step){
        MenuFlow f=new MenuFlow(p,0);
        for(int i=0;i<step;i++)expect(f.next(Rehearsal.DIALOGS[i],i,i*100)!=null);
        return f;
    }
    static void reject(MenuFlow f,String prompt,long now){
        expect(f.next(prompt,77,now)==null);
        expect(f.stage()==MenuFlow.Step.END);
        expect(f.next(Rehearsal.HOME,99,now+1)==null);
    }
    public static void main(String[] args){
        String[] values={"1","3",p.id,p.amount,"1"};
        MenuFlow f=at(0);
        for(int i=0;i<5;i++){
            expect(values[i].equals(f.next(Rehearsal.DIALOGS[i],i,100*i)));
            expect(f.next(Rehearsal.DIALOGS[i],i,100*i+5)==null);
        }
        expect(f.stage()==MenuFlow.Step.END);
        expect(Rehearsal.run(p).contains("Automation stops here"));
        expect("2".equals(at(0).next(" 1) Request Money\r\n 2) Send Money",10,2000)));
        expect("4".equals(at(1).next("1. Mobile Number\n4. UPI ID",10,2000)));
        expect(p.id.equals(at(2).next("Please enter beneficiary UPI ID:",10,2000)));
        expect(p.amount.equals(at(3).next("Name: Example Store\nEnter Amount (in Rs.)",10,2000)));
        expect("1".equals(at(4).next("Enter Remarks\nPress 1 to skip",10,2000)));
        expect("1".equals(at(4).next("Enter Remarks or 1 to skip",10,2000)));
        expect("1".equals(at(4).next("Enter Remarks (optional) or enter 1 to skip remarks",10,2000)));
        for(int i=0;i<5;i++){
            for(String wrong:new String[]{"UPI PIN","Enter UPI PIN","Please confirm transfer","Enter OTP",
                "Enter 4 digit PIN","Enter password","Send Money","Approve collect request",
                "Invalid response","Transaction successful","1. Confirm\n2. Cancel","","1 to save as beneficiary",
                "Enter amount and PIN","Enter PIN\n"+Rehearsal.DIALOGS[i],null}){
                reject(at(i),wrong,2100);
            }
            reject(at(i),Rehearsal.DIALOGS[i],22000);
        }
        reject(at(0),"1. Send money\n1. Request money",100);
        reject(at(0),"1. Send money\n2. Send money\n3. Check balance",100);
        reject(at(1),Rehearsal.HOME,500);
        reject(at(3),"Enter Amount to wrong@bank",500);
        reject(at(4),"Press 1 to pay",500);
        reject(at(4),"Enter remarks",500);
        MenuFlow timed=at(0);
        for(int i=0;i<4;i++)expect(timed.next(Rehearsal.DIALOGS[i],i,(i+1)*14000)!=null);
        reject(timed,Rehearsal.DIALOGS[4],60000);
        MenuFlow cancelled=at(2);
        cancelled.stop();
        reject(cancelled,Rehearsal.DIALOGS[2],500);
        MenuFlow probe=MenuFlow.probe(0);
        expect(probe.testing());
        expect("1".equals(probe.next(Rehearsal.HOME,1,100)));
        expect("3".equals(probe.next(Rehearsal.METHOD,2,200)));
        reject(probe,"Enter UPI ID",300);
        expect(probe.reachedAddress());
        for(String screen:Rehearsal.DIALOGS)expect(probe.next(screen,5,400)==null);
        for(String unexpected:new String[]{"Enter amount","Enter PIN","Enter OTP","1. Confirm","Enter remarks"}){
            MenuFlow test=MenuFlow.probe(0);
            test.next(Rehearsal.HOME,1,100);
            test.next(Rehearsal.METHOD,2,200);
            reject(test,unexpected,300);
            expect(!test.reachedAddress());
        }
        String live="Enter UPI ID.\nOr 00.Back";
        MenuFlow liveTest=MenuFlow.probe(0);
        expect("1".equals(liveTest.next(Rehearsal.HOME,1,100)));
        expect("3".equals(liveTest.next(Rehearsal.METHOD,2,200)));
        reject(liveTest,live,300);
        expect(liveTest.reachedAddress());
        MenuFlow transfer=at(2);
        expect(p.id.equals(transfer.next(live,3,300)));
        expect(transfer.next(live,3,305)==null);
        expect(p.amount.equals(transfer.next("Enter amount in Rs.\nOr 00.Back",4,400)));
        expect("1".equals(transfer.next("Enter remarks (1 to skip)\nOr 00.Back",5,500)));
        reject(at(2),live+"\nEnter PIN",450);
        reject(at(2),"Enter UPI ID.\nOr 00.Confirm",450);
        reject(at(2),"Enter UPI ID.\nOr 00.Back and send",450);
        MenuFlow repeated=MenuFlow.probe(0);
        String methods=Rehearsal.METHOD+"\nOr 00.Back";
        expect("1".equals(repeated.next(Rehearsal.HOME,1,100)));
        expect("3".equals(repeated.next(methods,2,200)));
        expect(repeated.next(methods,2,205)==null);
        expect(repeated.stage()==MenuFlow.Step.ADDRESS);
        expect(repeated.next(live,3,300)==null);
        expect(repeated.reachedAddress());
        expect(p.amount.equals(at(3).next("UPI ID: demo@example\nEnter amount in Rs.\nOr 00.Back",9,900)));
        reject(at(3),"UPI ID: wrong@bank\nEnter amount in Rs.",900);
        reject(at(3),"UPI ID: demo@example\nEnter amount and PIN",900);
        expect("1".equals(at(4).next("Enter Remarks.\nOr 1.Skip\nOr 00.Back",9,900)));
        reject(at(4),"Enter Remarks.\nOr 1.Pay",900);
        Payment mobile=Payment.byNumber("9000000000").withAmount("17.25");
        expect(mobile.mobile && !p.mobile);
        expect(Rehearsal.run(mobile).contains("Automation stops here"));
        expect(!Payment.parse("upi://pay?pa=9000000000@upi&phone=9000000000").mobile);
        for(String bad:new String[]{"", "900000000", "90000000000", "0900000000",
            "9000000000@upi", "9*00000000", "90000 0000", "900000000#", "+919000000000"}){
            try{Payment.byNumber(bad);throw new AssertionError("unsafe number");}
            catch(IllegalArgumentException expected){count++;}
        }
        for(String wording:new String[]{"Enter Mobile No.","Enter beneficiary mobile number.",
                "Please enter 10-digit mobile no.\nOr 00.Back","Enter mobile number of the beneficiary"}){
            MenuFlow m=new MenuFlow(mobile,0);
            expect("1".equals(m.next(Rehearsal.HOME,1,10)));
            expect("4".equals(m.next("1.UPI ID\n4.Mobile No.",2,20)));
            expect("9000000000".equals(m.next(wording,3,30)));
            expect("17.25".equals(m.next("To: 9000000000\nEnter Amount",4,40)));
            reject(m,"Enter UPI PIN",50);
            MenuFlow dry=MenuFlow.mobileProbe(0);
            expect("1".equals(dry.next(Rehearsal.HOME,1,10)));
            expect("1".equals(dry.next(Rehearsal.METHOD,2,20)));
            reject(dry,wording,30);
            expect(dry.reachedAddress());
        }
        for(String wrong:new String[]{"Enter UPI ID","Enter your mobile number","Enter mobile OTP",
                "Enter mobile PIN","Enter bank account","Enter Amount","Enter mobile number and confirm"}){
            MenuFlow m=new MenuFlow(mobile,0);
            m.next(Rehearsal.HOME,1,10);
            m.next(Rehearsal.METHOD,2,20);
            reject(m,wrong,30);
        }
        for(String wrong:new String[]{"Mobile No: 9111111111\nEnter Amount","To: wrong@demo\nEnter amount",
                "Invalid UPI ID","Mobile number not registered","Enter OTP"}){
            MenuFlow m=new MenuFlow(mobile,0);
            m.next(Rehearsal.HOME,1,10);
            m.next(Rehearsal.METHOD,2,20);
            m.next("Enter Mobile No.",3,30);
            reject(m,wrong,40);
        }
        reject(at(2),"Enter Mobile No.",300);
        reject(at(3),"Recipient is not a valid UPI ID",320);
        System.out.println(count+" menu flow assertions passed");
    }
}
