/*
 * An example. Turn it on with /script enable Welcome.
 * Then change something here, and use /script reload Welcome to see it.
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
		command("countdown", (sender, args) -> {
			int[] left = {args.length > 0 ? Integer.parseInt(args[0]) : 3};
			every(seconds(1), timer -> {
				if (left[0] > 0) {
					broadcast("<yellow>" + left[0]-- + "...");
				} else {
					broadcast("<gold><bold>Go!");
					timer.cancel();
				}
			});
		}).permission("welcome.countdown").tabComplete((sender, args) -> List.of("3", "5", "10"));
	}
}
