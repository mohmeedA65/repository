import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { mergeSources, stillWaiting, type OrderSource, type SourceKind, type WaitingSource } from '../lib/orderSources';
import { observeOrderSources, saveOrderSource } from '../lib/repository';

const keyOf = (ownerUid: string) => `farouk_order_sources_${ownerUid}`;

function readWaiting(ownerUid: string): WaitingSource[] {
  try {
    const list: unknown = JSON.parse(localStorage.getItem(keyOf(ownerUid)) ?? '[]');
    return Array.isArray(list) ? (list as WaitingSource[]).filter((s) => typeof s?.bookingId === 'string') : [];
  } catch {
    return [];
  }
}

export interface OrderSources {
  list: OrderSource[];
  /** false when the database does not accept these answers yet: they stay on this phone until it does. */
  shared: boolean;
  set: (bookingId: string, kind: SourceKind | '', campaign?: string) => void;
}

/** Where the client of each order came from. An answer is kept on this phone until the database has it. */
export function useOrderSources(ownerUid: string, allowed: boolean): OrderSources {
  const [server, setServer] = useState<OrderSource[]>([]);
  const [waiting, setWaiting] = useState<WaitingSource[]>([]);
  const [answered, setAnswered] = useState<'NOT_YET' | 'YES' | 'REFUSED'>('NOT_YET');
  const active = allowed ? ownerUid : '';
  const sending = useRef(false);

  useEffect(() => {
    setServer([]);
    setAnswered('NOT_YET');
    setWaiting(active ? readWaiting(active) : []);
    if (!active) return;
    return observeOrderSources(
      active,
      (list, fromServer) => {
        setServer(list);
        if (fromServer) setAnswered('YES');
      },
      () => setAnswered('REFUSED')
    );
  }, [active]);

  const keep = useCallback(
    (change: (now: WaitingSource[]) => WaitingSource[]) => {
      if (!active) return;
      const next = change(readWaiting(active));
      try {
        localStorage.setItem(keyOf(active), JSON.stringify(next));
      } catch {
        // No room or private mode: the answer still counts until the app is closed.
      }
      setWaiting(next);
    },
    [active]
  );

  // Send what waits as soon as the database takes it, one by one.
  useEffect(() => {
    if (answered !== 'YES' || waiting.length === 0 || sending.current) return;
    const news = stillWaiting(server, waiting);
    if (news.length < waiting.length) {
      keep((now) => stillWaiting(server, now));
      return;
    }
    const next = news[0];
    sending.current = true;
    saveOrderSource(active, next)
      .then(() => keep((now) => now.filter((w) => w.bookingId !== next.bookingId || w.updatedAtMillis !== next.updatedAtMillis)))
      .catch((err: { code?: string }) => {
        if (err.code === 'permission-denied') setAnswered('REFUSED');
      })
      .finally(() => {
        sending.current = false;
      });
  }, [answered, waiting, server, active, keep]);

  const set = useCallback(
    (bookingId: string, kind: SourceKind | '', campaign = '') => {
      // Always later than the answer it replaces, even when this phone's clock is behind.
      const before = server.find((s) => s.bookingId === bookingId)?.updatedAtMillis ?? 0;
      const answer: WaitingSource = { bookingId, kind, campaign: kind === 'AD' ? campaign.trim().slice(0, 160) : '', updatedAtMillis: Math.max(Date.now(), before + 1) };
      keep((now) => [...now.filter((w) => w.bookingId !== bookingId), answer]);
    },
    [server, keep]
  );

  const list = useMemo(() => mergeSources(server, waiting), [server, waiting]);
  return useMemo(() => ({ list, shared: answered !== 'REFUSED', set }), [list, answered, set]);
}
