# SQL Migrator

Author: @y9san9

One of the pain points when working with this backend is SQL schemas that have
to be managed manually. It's not something that blocks development, but
something people have to spend time on. Now that we have 3+ contributors, most
of them are eventual contributors, it gets tedious to set everything up and then
apply all migrations manually.

I suspect people use LLMs to set up local development environment and it's cool
if it's not used for the actual code, but it's not the right solution. The right
solution is to spend a few days designing a proper migration tool. I already
wrote a bunch of them and that's why I am kind of lazy to introduce such a tool
here. My previous iterations are not good enough to be reused.

I also don't want to have some heavy framework like Flyway. Ideally. If you
could argue why we do need one, then fine.

