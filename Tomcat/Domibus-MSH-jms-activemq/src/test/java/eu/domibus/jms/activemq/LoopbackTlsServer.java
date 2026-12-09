package eu.domibus.jms.activemq;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.net.InetAddress;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class LoopbackTlsServer implements AutoCloseable {
    private final SSLServerSocket listener;
    private final ExecutorService acceptor;

    LoopbackTlsServer(String identity, String password) throws Exception {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(HarmonyBrokerIdentity.load(identity, password).managers(), null, null);
        listener = (SSLServerSocket) context.getServerSocketFactory()
                .createServerSocket(0, 1, InetAddress.getLoopbackAddress());
        listener.setSoTimeout(10_000);
        acceptor = Executors.newSingleThreadExecutor();
    }

    String peer() throws Exception {
        Future<Void> accepted = acceptor.submit(() -> {
            try (SSLSocket socket = (SSLSocket) listener.accept()) {
                socket.setSoTimeout(10_000);
                socket.startHandshake();
            }
            return null;
        });
        Exception clientFailure = null;
        try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault()
                .createSocket(InetAddress.getLoopbackAddress(), listener.getLocalPort())) {
            socket.setSoTimeout(10_000);
            socket.startHandshake();
            return socket.getSession().getPeerPrincipal().getName();
        } catch (Exception failure) {
            clientFailure = failure;
            throw failure;
        } finally {
            try {
                accepted.get(10, TimeUnit.SECONDS);
            } catch (ExecutionException failure) {
                if (clientFailure == null) {
                    throw failure;
                }
                // The server also observes the client's rejected handshake.
                clientFailure.addSuppressed(failure);
            }
        }
    }

    @Override
    public void close() throws Exception {
        try {
            listener.close();
        } finally {
            acceptor.shutdown();
            if (!acceptor.awaitTermination(10, TimeUnit.SECONDS)) {
                acceptor.shutdownNow();
            }
        }
    }
}
