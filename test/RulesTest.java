import ir.smsguard.Rules;
import java.util.*;
public class RulesTest {
  static int fail=0;
  static void t(String sender,String text,boolean expect){
    List<String> kw=Arrays.asList("لغو11","جشنواره","قرعه کشی","حراج","تخفیف","ثبت نام کنید","شارژ رایگان");
    List<String> safe=Arrays.asList("رمز","کد تایید","واریز","برداشت","مانده","otp");
    List<String> pre=Arrays.asList("3000");
    List<String> allow=Arrays.asList("09121234567","Digikala");
    Rules.Verdict v=Rules.check(sender,text,kw,safe,pre,allow,true);
    boolean ok=v.spam==expect; if(!ok)fail++;
    System.out.println((ok?"OK  ":"FAIL")+" spam="+v.spam+" ["+v.reason+"] "+sender+" | "+text);
  }
  public static void main(String[] a){
    t("10004432","فروش ویژه پاییزه تا ۷۰٪ تخفیف! لغو ۱۱",true);
    t("50002","جشنواره بزرگ   لغو:11",true);
    t("+98 9000123","ثبت‌نام کنید و برنده شوید",true);
    t("20001","قرعه‌كشي ماهانه",true);           // arabic ye/kaf + zwnj
    t("30001234","نوبت شما فردا ساعت ۱۰",true);   // prefix 3000
    t("+9830001234","سلام",true);                 // prefix after 98
    t("10004432","رمز پویا: 123456",false);       // safe
    t("10004432","کد تایید شما 5521 است. لغو11",false); // safe wins
    t("+989121234567","حراج حراج",false);         // allowed sender
    t("مامان","تخفیف داره فروشگاه سر کوچه",false);  // named contact
    t("Digikala","حراج",false);
    t("10009","سفارش شما ارسال شد",false);
    t("2000","ل.غ.و 1 1",true);
    t("1000","OTP code 1234",false);
    System.out.println(fail==0?"ALL PASS":"FAILURES: "+fail);
    System.exit(fail);
  }
}
