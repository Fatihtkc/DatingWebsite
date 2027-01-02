import { useCallback, useEffect, useRef } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useGeolocation, type Coordinates, type LocationStatus } from '@/hooks/useGeolocation';
import { updateMyLocation } from './locationApi';
import { markSyncedThisSession, wasSyncedThisSession } from './locationSync';

export interface LocationUpdateControl {
  /** Browser geolocation status. */
  geoStatus: LocationStatus;
  /** Asks the browser for the position and sends it, even if it was already sent this session. */
  update: () => void;
  isSaving: boolean;
  isSaved: boolean;
  error: Error | null;
}

/**
 * Reads the browser's position and stores it on the server (PUT /api/users/me/location). With `auto`, it does
 * so once per browser session when the browser already has permission, so nobody is prompted unasked.
 * A successful update refreshes the nearby results, whose centre is the stored location.
 */
export function useLocationUpdate({ auto }: { auto: boolean }): LocationUpdateControl {
  const geo = useGeolocation();
  const { request, coords } = geo;
  const queryClient = useQueryClient();
  // Set when a position has been asked for and should be sent once it arrives.
  const sendNext = useRef(false);

  const save = useMutation({
    mutationFn: (position: Coordinates) => updateMyLocation(position),
    onSuccess: () => {
      markSyncedThisSession();
      void queryClient.invalidateQueries({ queryKey: ['discover'] });
    },
  });
  const { mutate } = save;

  useEffect(() => {
    if (!auto || wasSyncedThisSession()) return;
    navigator.permissions
      ?.query({ name: 'geolocation' })
      .then((status) => {
        if (status.state === 'granted') {
          sendNext.current = true;
          request();
        }
      })
      .catch(() => undefined);
  }, [auto, request]);

  useEffect(() => {
    if (coords && sendNext.current) {
      sendNext.current = false;
      mutate(coords);
    }
  }, [coords, mutate]);

  const update = useCallback(() => {
    sendNext.current = true;
    request();
  }, [request]);

  return { geoStatus: geo.status, update, isSaving: save.isPending, isSaved: save.isSuccess, error: save.error };
}
