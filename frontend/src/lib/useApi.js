import { useMemo } from 'react';
import { useAuth } from '../context/AuthContext.jsx';
import { createApi } from './api.js';

export function useApi() {
  const { getToken } = useAuth();
  return useMemo(() => createApi(getToken), [getToken]);
}
