package ojiuro;

/** Remembers the logged-in account (session token and name) between runs. Guests simply have no token. */
public final class AccountStore {
    private AccountStore() {}

    public static String authToken() { return UserPrefs.get("account.auth", ""); }
    public static String name() { return UserPrefs.get("account.name", ""); }
    public static boolean isLoggedIn() { return !authToken().isEmpty(); }

    public static void save(String auth, String name) {
        UserPrefs.set("account.auth", auth == null ? "" : auth);
        UserPrefs.set("account.name", name == null ? "" : name);
    }

    public static void clear() { save("", ""); }
}
