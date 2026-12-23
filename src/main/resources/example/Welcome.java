/*
 * An example. Turn it on with /script enable Welcome.
 * Then change something here and save it: the new version runs right away.
 */
public class Welcome extends Script {
	@Override
	public void load() {
		// Counts visits in a variable, so it still knows them after a restart.
		on(PlayerJoinEvent.class, event -> {
			Player player = event.getPlayer();
			long visits = vars.add("visits." + player.getUniqueId(), 1);
			send(player, "<green>Welcome, " + player.getName() + "! <gray>This is visit number " + visits + ".");
		});

		playerCommand("visits", (player, args) -> {
			send(player, "<gray>Your visits: <white>" + vars.getInt("visits." + player.getUniqueId()));
		});

		// "/countdown 5" counts down from 5. Without a number it starts at 3.
		command("countdown [from:1..60]", (sender, args) -> {
			int from = args.length > 0 ? Integer.parseInt(args[0]) : 3;
			repeat(from + 1, seconds(1), i -> {
				if (i < from) broadcast("<yellow>" + (from - i) + "...");
				else broadcast("<gold><bold>Go!");
			});
		}).permission("welcome.countdown");
	}
}
