# Third-party notices for Safe web

Steadfast's own code is under the PolyForm Shield License 1.0.0 (see LICENSE.md). Safe web uses the following, under their own licences.

## Adult-site list

The adult-site list is not shipped in the app. Safe web downloads the "porn only" hosts file of
[StevenBlack/hosts](https://github.com/StevenBlack/hosts) from GitHub when the filter is set up, and keeps only the site names, hashed and
de-duplicated, on the phone (`Blocklist.kt`, `HostsParser.kt`). A snapshot of it is used as a test fixture. That file merges several
public lists: hostsVN (bigdargon), Clefspeare13/pornhosts, Snuff hosts, Sinfonietta, Tiuxo and brijrajparmar27. Most are MIT licensed;
the lists by brijrajparmar27 and Tiuxo are CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/). Their authors are credited here as that licence asks.
The list is changed on the phone: names only, hashed, with subdomains of an already listed site removed and a few large shared
platforms left out.

StevenBlack/hosts licence:

The MIT License (MIT)

Copyright © 2026 Steven Black

Permission is hereby granted, free of charge, to any person obtaining a copy of
this software and associated documentation files (the “Software”), to deal in
the Software without restriction, including without limitation the rights to
use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
of the Software, and to permit persons to whom the Software is furnished to do
so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED “AS IS”, WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

## dnsjava

Safe web uses [dnsjava](https://github.com/dnsjava/dnsjava) 3.7.1 to read and write DNS messages.

Copyright (c) 1998-2019, Brian Wellington
Copyright (c) 2005 VeriSign. All rights reserved.
Copyright (c) 2019-2023, dnsjava authors

All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

3. Neither the name of the copyright holder nor the names of its
   contributors may be used to endorse or promote products derived from
   this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

## SafeSearch and YouTube Restricted host names

The names that Family-friendly mode steers to (`forcesafesearch.google.com`, `restrict.youtube.com`, `strict.bing.com`,
`safe.duckduckgo.com`) are the ones those services publish for network administrators. The family DNS hosts offered for the Private DNS
method (`family.adguard-dns.com`, `family.cloudflare-dns.com`) belong to their providers, who are not affiliated with Steadfast.
