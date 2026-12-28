package ojiuro.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.Consumer;

import net.AccountClient;
import ojiuro.AccountStore;
import ojiuro.I18n;

/** Sign in or register, match history, leaderboard, and deleting the account. */
public class AccountActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status, output;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    private void build() {
        LinearLayout page = Ui.page(this);
        Ui.heading(this, page, I18n.t("account.title"));
        boolean in = AccountStore.isLoggedIn();
        status = Ui.text(this, page, in ? "" : I18n.t("account.guest"), 15);
        if (!in) {
            EditText name = Ui.field(this, page, I18n.t("account.name"), false);
            EditText password = Ui.field(this, page, I18n.t("account.password"), true);
            EditText email = Ui.field(this, page, I18n.t("account.email"), false);
            for (EditText e : new EditText[] {name, password, email}) {
                e.setTextColor(0xFFFFFFFF);
                e.setHintTextColor(0x99FFFFFF);
            }
            LinearLayout row = Ui.row(this, page);
            Ui.button(this, row, I18n.t("account.login"), () -> signIn(() -> AccountClient.login(
                    name.getText().toString().trim(), password.getText().toString())));
            Ui.button(this, row, I18n.t("account.register"), () -> signIn(() -> AccountClient.register(
                    name.getText().toString().trim(), password.getText().toString(),
                    email.getText().toString().trim())));
            Ui.text(this, page, I18n.t("account.hint"), 12);
        } else {
            status.setText(I18n.t("account.loggedIn", AccountStore.name(), "…"));
            work(() -> AccountClient.me(AccountStore.authToken()), r -> {
                if (r.ok) status.setText(I18n.t("account.loggedIn", r.name, r.rating));
                else status.setText(r.error);
            });
            LinearLayout row = Ui.row(this, page);
            Ui.button(this, row, I18n.t("account.history"), this::history);
            Ui.button(this, row, I18n.t("account.logout"), () -> {
                String auth = AccountStore.authToken();
                AccountStore.clear();
                new Thread(() -> AccountClient.logout(auth)).start();
                build();
            });
            Ui.button(this, page, I18n.t("account.delete"), this::confirmDelete);
        }
        Ui.button(this, Ui.row(this, page), I18n.t("account.leaderboard"), this::leaderboard);
        output = Ui.text(this, page, "", 14);
    }

    /** Runs a server call off the screen's thread and hands back the answer. */
    private <T> void work(Supplier<T> call, Consumer<T> then) {
        new Thread(() -> {
            T value = call.get();
            handler.post(() -> { if (!isFinishing()) then.accept(value); });
        }).start();
    }

    private void signIn(Supplier<AccountClient.Result> call) {
        status.setText(I18n.t("account.working"));
        work(call, r -> {
            if (!r.ok) { status.setText(r.error); return; }
            AccountStore.save(r.auth, r.name);
            build();
        });
    }

    private void history() {
        output.setText(I18n.t("account.working"));
        work(() -> AccountClient.history(AccountStore.authToken()), (List<AccountClient.MatchRecord> rows) -> {
            if (rows.isEmpty()) { output.setText(I18n.t("account.history_empty")); return; }
            StringBuilder text = new StringBuilder();
            DateFormat format = DateFormat.getDateInstance(DateFormat.MEDIUM);
            for (AccountClient.MatchRecord m : rows) {
                text.append(format.format(new Date(m.date * 1000L))).append("  ")
                    .append(m.playerCount).append(' ').append(I18n.t("ui.players")).append(' ')
                    .append(m.draw ? "=" : m.won ? "✓" : "✗").append("  ").append(m.myScore)
                    .append(' ').append(I18n.t("unit.seeds"));
                if (m.ratingDelta != 0) text.append("  ").append(m.ratingDelta > 0 ? "+" : "").append(m.ratingDelta);
                text.append('\n');
            }
            output.setText(text.toString());
        });
    }

    private void leaderboard() {
        output.setText(I18n.t("account.working"));
        work(AccountClient::leaderboard, (List<AccountClient.Row> rows) -> {
            if (rows.isEmpty()) { output.setText(I18n.t("account.empty")); return; }
            StringBuilder text = new StringBuilder();
            int rank = 1;
            for (AccountClient.Row r : rows) {
                text.append(rank++).append(". ").append(r.name).append("  ").append(r.rating)
                    .append("  (").append(r.wins).append('/').append(r.losses).append('/').append(r.draws).append(")\n");
            }
            output.setText(text.toString());
        });
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this).setMessage(I18n.t("account.delete_confirm"))
                .setPositiveButton(I18n.t("account.delete_yes"), (d, w) -> {
                    String auth = AccountStore.authToken();
                    work(() -> AccountClient.deleteAccount(auth), error -> {
                        if (error != null && !error.isEmpty()) { status.setText(error); return; }
                        AccountStore.clear();
                        build();
                        status.setText(I18n.t("account.deleted"));
                    });
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}
