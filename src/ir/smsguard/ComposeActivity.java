package ir.smsguard;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Required for the default-SMS role. Hands "write a message" requests to the real SMS app. */
public class ComposeActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent src = getIntent();
        try {
            Intent fwd = new Intent(src.getAction(), src.getData());
            if (src.getExtras() != null) fwd.putExtras(src.getExtras());
            fwd.setPackage(SmsRole.previous(this));
            startActivity(fwd);
        } catch (Exception e) {
            Toast.makeText(this, "برای فرستادن پیامک، اول برنامه پیامک اصلی را دوباره پیش‌فرض کن.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, CleanActivity.class));
        }
        finish();
    }
}
