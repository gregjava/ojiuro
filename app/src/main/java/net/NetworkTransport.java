package net;

/**
 * A source of server-pushed updates for one room. Implementations must be safe to
 * stop() and restart() and must never crash the caller — transport failures are
 * reported via {@link GameClient.NetworkListener#onConnectionStateChanged}.
 *
 * The contract: after join() returns successfully, the transport calls
 * {@link GameClient.NetworkListener#onMoveReceived} for every state change the
 * server advertises (a move, a round start, an autoplay), and calls
 * onConnectionStateChanged(false) once the underlying channel is judged dead.
 */
public interface NetworkTransport {

    /** Start delivering events. Called once after the seat is claimed. */
    void start();

    /** Stop delivering events. Must be idempotent. */
    void stop();

    /** True if the underlying channel is currently believed healthy. */
    boolean isConnected();

    /** Human-readable name for logs: "WebSocket" or "HTTP polling". */
    String name();
}