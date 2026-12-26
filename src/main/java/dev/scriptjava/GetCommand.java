package dev.scriptjava;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** What /script get does: it saves a script from a website. Nothing of it runs until someone turns it on. */
final class GetCommand {
	/** Sites that show code on a page with more around it, and where the code alone is. */
	private static final Map<Pattern, String> PAGES = new LinkedHashMap<>();

	static {
		PAGES.put(Pattern.compile("https://github\\.com/([^/]+/[^/]+)/blob/([^?#]+).*"), "https://raw.githubusercontent.com/$1/$2");
		PAGES.put(Pattern.compile("https://gist\\.github\\.com/([^/]+/\\w+)/?(?:[?#].*)?"), "https://gist.github.com/$1/raw");
		PAGES.put(Pattern.compile("https://gitlab\\.com/(.+)/-/blob/([^?#]+).*"), "https://gitlab.com/$1/-/raw/$2");
		PAGES.put(Pattern.compile("https://(?:www\\.)?pastebin\\.com/(\\w+)/?"), "https://pastebin.com/raw/$1");
		PAGES.put(Pattern.compile("https://pastes\\.dev/(\\w+)/?"), "https://api.pastes.dev/$1");
	}

	private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/|//[^\\n]*", Pattern.DOTALL);
	private static final Pattern SCRIPT = Pattern.compile("\\bclass\\s+([A-Za-z_]\\w*)\\s+extends\\s+(?:dev\\.scriptjava\\.)?Script\\b");
	private static final String START = "https://";

	private final ScriptManager scripts;
	private final Platform platform;

	GetCommand(ScriptManager scripts, Platform platform) {
		this.scripts = scripts;
		this.platform = platform;
	}

	void run(String link, CommandSender who) {
		if (link.isEmpty()) {
			send(who, NamedTextColor.RED, "From where? Use /script get <link>. The link has to start with " + START + ".");
			return;
		}
		URI address = address(link);
		if (address == null) {
			send(who, NamedTextColor.RED, "'" + link + "' isn't a link. It has to start with " + START + ".");
			return;
		}
		if (!address.getScheme().equalsIgnoreCase("https") && !isThisComputer(address.getHost())) {
			send(who, NamedTextColor.RED, "Links have to start with " + START + ". With http://, others can change the script on its way to you.");
			return;
		}
		send(who, NamedTextColor.GRAY, "Asking " + address.getHost() + "...");
		platform.runAsync(() -> {
			String code;
			try {
				code = Web.text(Web.to(address).build());
			} catch (WebException e) {
				platform.runSync(() -> send(who, NamedTextColor.RED, e.getMessage()));
				return;
			} catch (InterruptedException e) {
				// The server stops.
				Thread.currentThread().interrupt();
				return;
			}
			platform.runSync(() -> save(code, who));
		});
	}

	/** Null when it isn't one. */
	private static URI address(String link) {
		try {
			URI address = new URI(codeAt(link));
			return address.getHost() != null && address.getScheme().matches("(?i)https?") ? address : null;
		} catch (URISyntaxException e) {
			return null;
		}
	}

	/** Nobody is in between then. */
	private static boolean isThisComputer(String host) {
		return host.equals("127.0.0.1") || host.equalsIgnoreCase("localhost");
	}

	/** People copy the link of the page that they see. This gives the one of the code on it. */
	static String codeAt(String link) {
		for (Map.Entry<Pattern, String> page : PAGES.entrySet()) {
			Matcher matcher = page.getKey().matcher(link);
			if (matcher.matches()) return matcher.replaceFirst(page.getValue());
		}
		return link;
	}

	private void save(String code, CommandSender who) {
		if (code.stripLeading().matches("(?is)<(!doctype|html)\\b.*")) {
			send(who, NamedTextColor.RED, "That's a web page with more than a script on it. Look for a button like \"Raw\" there, and use the link of that.");
			return;
		}
		String name = className(code);
		if (name == null) {
			send(who, NamedTextColor.RED, "There's no script behind this link. A script has a class that extends Script.");
			return;
		}
		if (!scripts.addDisabled(name, code, who)) return;
		send(who, NamedTextColor.GREEN, name + " is in scripts/-" + name + ScriptFile.EXTENSION + " now. It's disabled, so it doesn't run yet.");
		String warning = "A script can do anything on the server's computer, so read it before you turn it on";
		String enable = "/script enable " + name;
		if (!(who instanceof Player)) {
			send(who, NamedTextColor.YELLOW, warning + " with " + enable + ".");
			return;
		}
		send(who, NamedTextColor.YELLOW, warning + ".");
		who.sendMessage(AdminCommand.clickable("Click here to read it.", ClickEvent.runCommand("/script edit " + name), "It opens in the game")
				.color(NamedTextColor.YELLOW));
		who.sendMessage(AdminCommand.clickable("Click here to turn it on.", ClickEvent.suggestCommand(enable), "Then press Enter")
				.color(NamedTextColor.YELLOW));
	}

	/** What the script in this file is called, or null when there's none. */
	static String className(String code) {
		Matcher script = SCRIPT.matcher(COMMENT.matcher(code).replaceAll(" "));
		return script.find() ? script.group(1) : null;
	}

	private static void send(CommandSender who, TextColor color, String text) {
		who.sendMessage(Component.text(text, color));
	}
}
