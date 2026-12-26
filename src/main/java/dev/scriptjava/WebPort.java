package dev.scriptjava;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.kyori.adventure.key.Key;

/**
 * A small web server on the port of the game, because that's often the only one that a server has. When the first letters that
 * someone sends are those of a browser, they get an answer from here. Everyone else goes on to the game. It can also have a
 * port of its own.
 */
final class WebPort {
	/** What a browser gets. */
	record Answer(int status, String type, byte[] content) {
		static Answer text(int status, String text) {
			return new Answer(status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
		}
	}

	interface Pages {
		/** Runs on a thread of the network, so it has to be quick. The answer can come later. */
		void open(FullHttpRequest request, Consumer<Answer> answer);
	}

	/** Paper lets plugins add something to new connections, but this isn't in its API. */
	private static final String LISTENERS = "io.papermc.paper.network.ChannelInitializeListenerHolder";
	private static final String LISTENER = "io.papermc.paper.network.ChannelInitializeListener";
	private static final Key NAME = Key.key(Marks.NAMESPACE, "web");
	/** What Paper calls the handler that ends connections where nothing happens, and the one for proxies. */
	private static final String TIMEOUT = "timeout";
	private static final String PROXY = "haproxy-handler";
	private static final int TIMEOUT_SECONDS = 30;
	private static final int LARGEST_REQUEST = 1_000_000;
	/** Enough for a big file over a slow line. */
	private static final int LONGEST_MINUTES = 10;

	private final Pages pages;
	private EventLoopGroup threads;
	private Channel own;
	private boolean onGamePort;

	WebPort(Pages pages) {
		this.pages = pages;
	}

	/** @throws ReflectiveOperationException when this server is too different */
	void openOnGamePort() throws ReflectiveOperationException {
		Class<?> listener = Class.forName(LISTENER);
		Object ours = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (self, method, args) -> switch (method.getName()) {
			case "afterInitChannel" -> {
				guard((Channel) args[0]);
				yield null;
			}
			case "equals" -> self == args[0];
			case "hashCode" -> System.identityHashCode(self);
			default -> "script.java";
		});
		Class.forName(LISTENERS).getMethod("addListener", Key.class, listener).invoke(null, NAME, ours);
		onGamePort = true;
	}

	/** For a connection to the game. */
	void guard(Channel channel) {
		// A proxy says something itself before the game or the browser does.
		if (channel.pipeline().get(PROXY) != null) channel.pipeline().addAfter(PROXY, null, new Door(false));
		else channel.pipeline().addFirst(new Door(false));
	}

	/** @throws Exception when something else has the port already */
	void openOwn(int port) throws Exception {
		threads = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
		try {
			own = new ServerBootstrap().group(threads).channel(NioServerSocketChannel.class).childHandler(new ChannelInitializer<>() {
				@Override
				protected void initChannel(Channel channel) {
					channel.pipeline().addLast(TIMEOUT, new ReadTimeoutHandler(TIMEOUT_SECONDS)).addLast(new Door(true));
				}
			}).bind(new InetSocketAddress(port)).sync().channel();
		} catch (Exception e) {
			close();
			throw e;
		}
	}

	/** Downloads from the port of the game go on until they're done. */
	void close() {
		if (onGamePort) {
			try {
				Class.forName(LISTENERS).getMethod("removeListener", Key.class).invoke(null, NAME);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("It worked before", e);
			}
			onGamePort = false;
		}
		// Stopping the threads doesn't always close it. It waits for both, because it may be opened again right away.
		if (own != null) own.close().syncUninterruptibly();
		own = null;
		if (threads != null) threads.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
		threads = null;
	}

	/** Looks who's there. */
	private final class Door extends ByteToMessageDecoder {
		private static final List<String> BROWSERS = List.of("GET ", "HEAD ", "POST ");

		private final boolean onlyBrowsers;

		Door(boolean onlyBrowsers) {
			this.onlyBrowsers = onlyBrowsers;
		}

		@Override
		protected void decode(ChannelHandlerContext context, ByteBuf received, List<Object> out) {
			for (String start : BROWSERS) {
				int length = Math.min(received.readableBytes(), start.length());
				if (!received.toString(received.readerIndex(), length, StandardCharsets.US_ASCII).equals(start.substring(0, length))) continue;
				if (length == start.length()) letIn(context);
				// Otherwise the rest is still on its way.
				return;
			}
			// Without this handler, the next one gets what came until now.
			if (onlyBrowsers) context.close();
			else context.pipeline().remove(this);
		}

		private void letIn(ChannelHandlerContext context) {
			ChannelPipeline pipeline = context.pipeline();
			pipeline.addAfter(context.name(), null, new Desk());
			pipeline.addAfter(context.name(), null, new HttpObjectAggregator(LARGEST_REQUEST));
			pipeline.addAfter(context.name(), null, new HttpServerCodec());
			pipeline.remove(this);
		}

		@Override
		public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
			context.close();
		}
	}

	/** Gives one answer and closes the door again. The game behind it never hears about it. */
	private final class Desk extends SimpleChannelInboundHandler<FullHttpRequest> {
		@Override
		protected void channelRead0(ChannelHandlerContext context, FullHttpRequest request) {
			// While someone downloads something, they don't say anything.
			if (context.pipeline().get(TIMEOUT) != null) context.pipeline().remove(TIMEOUT);
			context.executor().schedule(() -> context.close(), LONGEST_MINUTES, TimeUnit.MINUTES);
			if (!request.decoderResult().isSuccess()) {
				send(context, Answer.text(400, "That isn't a request that a browser would send."));
				return;
			}
			pages.open(request, answer -> send(context, answer));
		}

		private static void send(ChannelHandlerContext context, Answer answer) {
			FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.valueOf(answer.status()),
					Unpooled.wrappedBuffer(answer.content()));
			response.headers().set(HttpHeaderNames.CONTENT_TYPE, answer.type()).set(HttpHeaderNames.CONTENT_LENGTH, answer.content().length)
					.set(HttpHeaderNames.CONNECTION, "close");
			context.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
		}

		@Override
		public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
			// They went away, or sent too much.
			context.close();
		}
	}
}
