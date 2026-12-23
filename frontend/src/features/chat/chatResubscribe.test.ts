import { beforeEach, describe, expect, it, vi } from 'vitest';

/**
 * Messages sent while a view was not yet (or no longer) subscribed never reach it over the socket. Found in Firefox,
 * whose WebSocket handshake took about 2 s on the E2E stack: the history was read first, the topic was subscribed
 * after, and a message sent in between stayed missing until a reload. The same gap opens on every reconnect. The
 * socket now tells the view each time its subscription becomes active, and the view reloads its history then.
 */
type Config = { onConnect: () => void; onWebSocketClose: () => void };
const fake = vi.hoisted(() => ({ config: null as unknown, client: null as unknown as { connected: boolean; subscribe: ReturnType<typeof vi.fn> } }));

vi.mock('@stomp/stompjs', () => ({
  Client: class {
    connected = false;
    active = true;
    subscribe = vi.fn(() => ({ unsubscribe: vi.fn() }));
    activate = vi.fn();
    deactivate = vi.fn(async () => {});
    publish = vi.fn();
    constructor(config: unknown) {
      fake.config = config;
      fake.client = this;
    }
  },
}));

const { ChatSocket } = await import('./chatSocket');

function connect() {
  fake.client.connected = true;
  (fake.config as Config).onConnect();
}

function dropConnection() {
  fake.client.connected = false;
  (fake.config as Config).onWebSocketClose();
}

describe('ChatSocket subscription notices', () => {
  let socket: InstanceType<typeof ChatSocket>;
  beforeEach(() => {
    socket = new ChatSocket();
    socket.acquire();
  });

  it('tells the view once the topic is subscribed, not before', () => {
    const onSubscribed = vi.fn();
    socket.subscribe(7, vi.fn(), undefined, undefined, onSubscribed);
    expect(onSubscribed).not.toHaveBeenCalled(); // still connecting: nothing is heard yet

    connect();
    expect(fake.client.subscribe).toHaveBeenCalledWith('/topic/conversations/7', expect.any(Function));
    expect(onSubscribed).toHaveBeenCalledTimes(1);
  });

  it('tells the view again after every reconnect', () => {
    const onSubscribed = vi.fn();
    socket.subscribe(7, vi.fn(), undefined, undefined, onSubscribed);
    connect();
    dropConnection();
    expect(onSubscribed).toHaveBeenCalledTimes(1);

    connect();
    expect(onSubscribed).toHaveBeenCalledTimes(2);
  });

  it('tells a view at once when the socket is already connected, and a second view of a held topic too', () => {
    connect();
    const first = vi.fn();
    const second = vi.fn();
    socket.subscribe(7, vi.fn(), undefined, undefined, first);
    expect(first).toHaveBeenCalledTimes(1);

    socket.subscribe(7, vi.fn(), undefined, undefined, second);
    expect(second).toHaveBeenCalledTimes(1);
    expect(first).toHaveBeenCalledTimes(1);
    expect(fake.client.subscribe).toHaveBeenCalledTimes(2); // the error queue and the one topic subscription
  });

  it('stops telling a view that left', () => {
    const onSubscribed = vi.fn();
    const leave = socket.subscribe(7, vi.fn(), undefined, undefined, onSubscribed);
    const stay = vi.fn();
    socket.subscribe(7, vi.fn(), undefined, undefined, stay);
    leave();
    connect();
    expect(onSubscribed).not.toHaveBeenCalled();
    expect(stay).toHaveBeenCalledTimes(1);
  });
});
