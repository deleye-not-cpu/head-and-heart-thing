# Head and Heart Thing

## Gamerules

The mod adds two world gamerules. Run these as an operator or from the server console:

- `/gamerule hhLoseHeartOnDeath false` stops deaths from removing max-health hearts. Set it to `true` to enable heart loss.
- `/gamerule hhRevivalHeart true` enables Revival Hearts. Set it to `false` to disable their recipe result, use, and revival picker.

Both rules are saved with the world. Defaults are `hhLoseHeartOnDeath true` and `hhRevivalHeart false`. With Revival Hearts disabled and heart loss enabled, dying with one heart reduces max health to half a heart without a zero-heart ban.

## Setup

For Fabric project setup instructions, see the [Fabric documentation](https://docs.fabricmc.net/develop/getting-started/creating-a-project#setting-up).

## License

This template is available under the GNU General Public License v3.0.
