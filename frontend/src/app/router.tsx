import { createBrowserRouter, Navigate } from 'react-router';
import { PublicOnly, RequireAuth } from '@/features/auth/guards';
import { t } from '@/i18n';
import { AuthLayout } from '@/layouts/AuthLayout';
import { PublicLayout } from '@/layouts/PublicLayout';
import { StaffLayout } from '@/layouts/StaffLayout';
import { UserLayout } from '@/layouts/UserLayout';
import { getModerator } from '@/features/moderation/moderationApi';
import { getStaff } from '@/features/staff/staffApi';
import { BlockedUsersPage } from '@/pages/app/BlockedUsersPage';
import { ConversationsPage } from '@/pages/app/ConversationsPage';
import { DiscoverPage } from '@/pages/app/DiscoverPage';
import { EditProfilePage } from '@/pages/app/EditProfilePage';
import { LikesPage } from '@/pages/app/LikesPage';
import { MatchesPage } from '@/pages/app/MatchesPage';
import { MyProfilePage } from '@/pages/app/MyProfilePage';
import { NotificationsPage } from '@/pages/app/NotificationsPage';
import { SettingsPage } from '@/pages/app/SettingsPage';
import { UserProfilePage } from '@/pages/app/UserProfilePage';
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage';
import { SignupPage } from '@/pages/auth/SignupPage';
import { ManagerDashboardPage } from '@/pages/manager/ManagerDashboardPage';
import { ReportsPage } from '@/pages/manager/ReportsPage';
import { StaffActionsPage } from '@/pages/manager/StaffActionsPage';
import { StaffAccountsPage } from '@/pages/manager/StaffAccountsPage';
import { ComplaintDetailPage } from '@/pages/moderator/ComplaintDetailPage';
import { ComplaintsPage } from '@/pages/moderator/ComplaintsPage';
import { ModeratorDashboardPage } from '@/pages/moderator/ModeratorDashboardPage';
import { ModeratorUserPage } from '@/pages/moderator/ModeratorUserPage';
import { AppealsPage } from '@/pages/moderator/AppealsPage';
import { PendingImagesPage } from '@/pages/moderator/PendingImagesPage';
import { VerificationsPage } from '@/pages/moderator/VerificationsPage';
import { PendingUsersPage } from '@/pages/moderator/PendingUsersPage';
import { PhotoReviewsPage } from '@/pages/moderator/PhotoReviewsPage';
import { StaffPasswordPage } from '@/pages/moderator/StaffPasswordPage';
import { StaffProfilePage } from '@/pages/moderator/StaffProfilePage';
import { UserSearchPage } from '@/pages/moderator/UserSearchPage';
import { LandingPage } from '@/pages/public/LandingPage';
import { NotFoundPage } from '@/pages/public/NotFoundPage';
import { APP_ROUTES, MANAGER_ROUTES, MODERATOR_ROUTES, ROUTES } from '@/routes';
import { Role } from '@/types/enums';

const MODERATOR_NAV = [
  { to: MODERATOR_ROUTES.home, label: t('Overview'), end: true },
  { to: MODERATOR_ROUTES.pendingUsers, label: t('Awaiting approval') },
  { to: MODERATOR_ROUTES.pendingImages, label: t('Photos') },
  { to: MODERATOR_ROUTES.photoReviews, label: t('Photo history') },
  { to: MODERATOR_ROUTES.verifications, label: t('Verifications') },
  { to: MODERATOR_ROUTES.complaints, label: t('Complaints') },
  { to: MODERATOR_ROUTES.appeals, label: t('Ban appeals') },
  { to: MODERATOR_ROUTES.users, label: t('People') },
  { to: MODERATOR_ROUTES.profile, label: t('Profile') },
] as const;

const MANAGER_NAV = [
  { to: MANAGER_ROUTES.home, label: t('Overview'), end: true },
  { to: MANAGER_ROUTES.reports, label: t('Reports') },
  { to: MANAGER_ROUTES.moderators, label: t('Moderators') },
  { to: MANAGER_ROUTES.managers, label: t('Managers') },
  { to: MANAGER_ROUTES.staffActions, label: t('Staff history') },
  { to: MANAGER_ROUTES.users, label: t('People') },
  { to: MANAGER_ROUTES.pendingImages, label: t('Photos') },
  { to: MANAGER_ROUTES.photoReviews, label: t('Photo history') },
  { to: MANAGER_ROUTES.verifications, label: t('Verifications') },
  { to: MANAGER_ROUTES.complaints, label: t('Complaints') },
  { to: MANAGER_ROUTES.appeals, label: t('Ban appeals') },
  { to: MANAGER_ROUTES.profile, label: t('Profile') },
] as const;

export const router = createBrowserRouter([
  {
    // Member area: its own layout (and chat connection owner).
    element: <RequireAuth allow={[Role.USER]} />,
    children: [
      {
        element: <UserLayout />,
        children: [
          { path: APP_ROUTES.home, element: <Navigate to={APP_ROUTES.discover} replace /> },
          { path: APP_ROUTES.discover, element: <DiscoverPage /> },
          { path: '/app/users/:userId', element: <UserProfilePage /> },
          { path: APP_ROUTES.likes, element: <LikesPage /> },
          { path: APP_ROUTES.matches, element: <MatchesPage /> },
          { path: APP_ROUTES.conversations, element: <ConversationsPage /> },
          { path: '/app/conversations/:userId', element: <ConversationsPage /> },
          { path: APP_ROUTES.profile, element: <MyProfilePage /> },
          { path: APP_ROUTES.settings, element: <SettingsPage /> },
          { path: APP_ROUTES.editProfile, element: <EditProfilePage /> },
          { path: APP_ROUTES.blockedUsers, element: <BlockedUsersPage /> },
          { path: APP_ROUTES.notifications, element: <NotificationsPage /> },
          { path: '/app/*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
  {
    element: <RequireAuth allow={[Role.MODERATOR]} />,
    children: [
      {
        element: <StaffLayout label={t('Moderator')} homeTo={MODERATOR_ROUTES.home} items={MODERATOR_NAV} />,
        children: [
          { path: MODERATOR_ROUTES.home, element: <ModeratorDashboardPage /> },
          { path: MODERATOR_ROUTES.pendingUsers, element: <PendingUsersPage /> },
          { path: MODERATOR_ROUTES.pendingImages, element: <PendingImagesPage /> },
          { path: MODERATOR_ROUTES.verifications, element: <VerificationsPage /> },
          { path: MODERATOR_ROUTES.photoReviews, element: <PhotoReviewsPage /> },
          { path: MODERATOR_ROUTES.complaints, element: <ComplaintsPage /> },
          { path: MODERATOR_ROUTES.appeals, element: <AppealsPage /> },
          { path: '/moderator/complaints/:complaintId', element: <ComplaintDetailPage /> },
          { path: MODERATOR_ROUTES.users, element: <UserSearchPage /> },
          { path: '/moderator/users/:userId', element: <ModeratorUserPage /> },
          {
            path: MODERATOR_ROUTES.profile,
            element: (
              <StaffProfilePage
                load={getModerator}
                queryKey="moderator"
                passwordTo={MODERATOR_ROUTES.password}
                editNote={t("Your details are managed by a manager: moderators can't edit their own profile.")}
              />
            ),
          },
          { path: MODERATOR_ROUTES.password, element: <StaffPasswordPage backTo={MODERATOR_ROUTES.profile} /> },
          { path: '/moderator/*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
  {
    // Manager area: staff accounts, people, photos and complaints (read-only for managers: dismissing is a moderator action).
    element: <RequireAuth allow={[Role.MANAGER]} />,
    children: [
      {
        element: <StaffLayout label={t('Manager')} homeTo={MANAGER_ROUTES.home} items={MANAGER_NAV} />,
        children: [
          { path: MANAGER_ROUTES.home, element: <ManagerDashboardPage /> },
          { path: MANAGER_ROUTES.reports, element: <ReportsPage /> },
          { path: MANAGER_ROUTES.staffActions, element: <StaffActionsPage /> },
          { path: MANAGER_ROUTES.moderators, element: <StaffAccountsPage kind="moderator" /> },
          { path: MANAGER_ROUTES.managers, element: <StaffAccountsPage kind="manager" /> },
          { path: MANAGER_ROUTES.users, element: <UserSearchPage /> },
          { path: '/manager/users/:userId', element: <ModeratorUserPage /> },
          { path: MANAGER_ROUTES.pendingImages, element: <PendingImagesPage /> },
          { path: MANAGER_ROUTES.verifications, element: <VerificationsPage /> },
          { path: MANAGER_ROUTES.photoReviews, element: <PhotoReviewsPage /> },
          { path: MANAGER_ROUTES.complaints, element: <ComplaintsPage /> },
          { path: MANAGER_ROUTES.appeals, element: <AppealsPage /> },
          { path: '/manager/complaints/:complaintId', element: <ComplaintDetailPage /> },
          {
            path: MANAGER_ROUTES.profile,
            element: (
              <StaffProfilePage
                load={(id, signal) => getStaff('manager', id, signal)}
                queryKey="manager"
                passwordTo={MANAGER_ROUTES.password}
                editNote={t('You can edit your details, including your photo, under Managers.')}
              />
            ),
          },
          { path: MANAGER_ROUTES.password, element: <StaffPasswordPage backTo={MANAGER_ROUTES.profile} /> },
          { path: '/manager/*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
  {
    element: <PublicLayout />,
    children: [
      { path: ROUTES.home, element: <LandingPage /> },
      {
        // Form beside a stock photo (from 56rem).
        element: <AuthLayout />,
        children: [
          { element: <PublicOnly />, children: [{ path: ROUTES.login, element: <LoginPage /> }] },
          // Not behind PublicOnly: the signup flow stays open after the account exists, for the photos step.
          { path: ROUTES.signup, element: <SignupPage /> },
          { path: ROUTES.forgotPassword, element: <ForgotPasswordPage /> },
          { path: ROUTES.resetPassword, element: <ResetPasswordPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]);
