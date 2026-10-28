import { UI_ROUTES, getRoleLandingPath, getVisibleUiRoutes } from '../config/roleUiMap';

// Route catalogue sống trong roleUiMap.tsx; runtime vẫn lọc bằng grant hiệu lực.
export const ADMIN_ENTRIES = UI_ROUTES.filter((entry) => entry.portal === 'admin')
  .map(({ path, permissions, roles }) => ({ path, permissions, roles }));

export const canEnterAdmin = (permissions = [], roles = []) => getVisibleUiRoutes(permissions, roles, 'admin').length > 0;

export const getLandingPath = (permissions = [], roles = []) => getRoleLandingPath(roles, permissions);
