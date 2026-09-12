# Embedded assistant

The editor runs ADK in its own process. Redis stores the existing assistant events.
The editor does not call the assistant HTTP server.
Model providers still use their own network APIs.

Set the Redis URL and password in the agent settings.
The default URL is `redis://127.0.0.1:6379/1`.
For an ACL user, use `redis://user@host:6379/1` and the separate password field.
The password uses PasswordSafe. `ASSISTANT_REDIS_URI` overrides both settings.
Redis must be available before a task starts.

The stream uses `app:assistant_tasks`, with the existing `task_id` and `data` fields.
The editor reads with `XREAD` and filters records by task ID.
Each task has its own blocking connection and cursor.
A consumer group would distribute records between tasks, so this reader uses independent cursors.
Reads retain the records for replay. The store limits the stream to approximately 20,000 records.
Redis persistence settings control whether records survive a Redis restart.
The model task itself does not resume after an editor restart.

The runtime, protocol, and transport sources come from the local `ant-agent-java` snapshot from 2026-09-12.
The `.iml` files pin the required external libraries and their checksums.
The editor build includes these sources and does not need a sibling checkout or local Maven artifacts.

Run the editor tests:

```sh
./tests.cmd --module intellij.platform.ide.aiChatSessions.tests --test 'com.intellij.platform.ide.aiChatSessions.*Test'
```

Run the runtime tests:

```sh
./tests.cmd --module intellij.platform.ide.aiChatSessions.agent.tests --test 'com.antadmin.assistant.*Test'
```

Set `ASSISTANT_TEST_REDIS_URI` to run the Redis integration test too.
Use a separate Redis instance for this test.
