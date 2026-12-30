# Game builds

Each game build has a `sapphire-runtime.json` listing its files and how to start it ([schema](sapphire-runtime.schema.json)).

- The launcher only accepts builds from the signed game index or its own list of builds.
- Every file is checked against its SHA-256 before the game starts.
- Paths are relative, use forward slashes and can't leave the build's folder.
- Settings and worlds are in `game/<version>`.

The launcher fills in the account when starting the game:

```text
--username ${auth_player_name}
--uuid ${auth_uuid}
--accessToken ${auth_access_token}
--userType ${auth_user_type}
--userProperties ${auth_user_properties}
```

`-Dsapphire.accountBridge=stdio` lets players switch accounts from the title screen.
