package vn.edu.lwd7071.androidfinalproject.ui.call;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.firebase.auth.FirebaseAuth;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class CallIceProductionTest {
    @Test public void signedInPhoneReceivesProductionTurnConfiguration() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments()
                .getString("productionCallIce")));
        assumeTrue(BuildConfig.MESSAGE_API_BASE_URL.contains("convo-api-delta.vercel.app"));
        assertNotNull("Sign in to Convo on this phone before testing TURN",
                FirebaseAuth.getInstance().getCurrentUser());
        JSONObject response = CallApi.send(new JSONObject().put("action", "ice"));
        var servers = response.getJSONArray("iceServers");
        boolean hasTurn = false;
        StringBuilder shape = new StringBuilder();
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.getJSONObject(i);
            var urls = server.optJSONArray("urls");
            int count = urls == null ? 1 : urls.length();
            for (int j = 0; j < count; j++) {
                String url = urls == null ? server.optString("urls") : urls.optString(j);
                if (shape.length() > 0) shape.append(',');
                shape.append(url.startsWith("turns:") ? "turns" : url.startsWith("turn:")
                        ? "turn" : url.startsWith("stun:") ? "stun" : "other");
                if (url.startsWith("turn:") || url.startsWith("turns:")) {
                    hasTurn |= !server.optString("username").isEmpty()
                            && !server.optString("credential").isEmpty();
                }
            }
        }
        assertTrue("Expected authenticated TURN servers from Production; URL types=" + shape, hasTurn);
    }
}
