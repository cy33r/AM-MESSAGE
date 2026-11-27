import ir.smsguard.Rules;
import java.util.*;
public class BlockTest {
  public static void main(String[] a){
    List<String> e=Collections.emptyList();
    List<String> kw=Arrays.asList("لغو11"); List<String> safe=Arrays.asList("رمز");
    List<String> blocked=Arrays.asList("30001234","+985000777");
    List<String> allow=Arrays.asList("09121234567");
    int f=0;
    Object[][] cases={
      {"30001234","سلام",true},{"+9830001234","سلام",true},{"5000777","هر چی",true},
      {"30001235","سلام",false},{"30001234","رمز 1234",true},
      {"+989121234567","لغو11",false},{"300012345","سلام",false}};
    for(Object[] c:cases){
      Rules.Verdict v=Rules.check((String)c[0],(String)c[1],kw,safe,e,allow,blocked,true);
      boolean ok=v.spam==(Boolean)c[2]; if(!ok)f++;
      System.out.println((ok?"OK ":"FAIL ")+c[0]+" -> "+v.spam);
    }
    System.exit(f);
  }
}
