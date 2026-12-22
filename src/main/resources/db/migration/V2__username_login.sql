-- People sign in with a username. Anyone created earlier keeps their email as the username.
alter table app_user rename column email to username;
alter table app_user drop column name;
